package com.smartspend.rag;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cross-encoder over the quantized ONNX export of {@code cross-encoder/ms-marco-TinyBERT-L-2-v2}.
 * Candidates are scored as a batch. Sequence length is fixed at 128, the model's usual cap.
 */
public final class OnnxCrossEncoder implements CrossEncoder, AutoCloseable {

    public static final String NAME = "onnx-ms-marco-TinyBERT-L-2-v2";
    static final int MAX_LENGTH = 128;

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final BertWordPieceTokenizer tokenizer;
    private final String inputIds;
    private final String attentionMask;
    private final String tokenTypeIds;
    private final String outputName;

    public OnnxCrossEncoder(byte[] model, byte[] tokenizerJson) throws OrtException, IOException {
        this.environment = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(2);
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        this.session = environment.createSession(model, options);
        this.tokenizer = new BertWordPieceTokenizer(new java.io.ByteArrayInputStream(tokenizerJson));
        Set<String> inputs = session.getInputNames();
        this.inputIds = require(inputs, "input_ids");
        this.attentionMask = require(inputs, "attention_mask");
        this.tokenTypeIds = inputs.contains("token_type_ids") ? "token_type_ids" : null;
        this.outputName = session.getOutputNames().contains("logits")
                ? "logits"
                : session.getOutputNames().iterator().next();
    }

    public static OnnxCrossEncoder fromClasspath() throws IOException, OrtException {
        ClassLoader loader = OnnxCrossEncoder.class.getClassLoader();
        try (InputStream model = loader.getResourceAsStream("reranker/model_quantized.onnx");
             InputStream tokenizer = loader.getResourceAsStream("reranker/tokenizer.json")) {
            if (model == null || tokenizer == null) {
                throw new IOException("reranker model resources are not on the classpath");
            }
            return new OnnxCrossEncoder(model.readAllBytes(), tokenizer.readAllBytes());
        }
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public double score(String query, String document) {
        return scoreAll(query, List.of(document == null ? "" : document))[0];
    }

    @Override
    public List<RetrievedChunk> rerank(String query, List<RetrievedChunk> candidates, int limit) {
        if (candidates.isEmpty() || limit <= 0) {
            return List.of();
        }
        List<String> documents = candidates.stream().map(RetrievedChunk::text).toList();
        double[] scores = scoreAll(query, documents);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingDouble((Integer index) -> scores[index]).reversed().thenComparingInt(index -> index));
        int keep = Math.min(limit, order.size());
        List<RetrievedChunk> ranked = new ArrayList<>(keep);
        for (int i = 0; i < keep; i++) {
            int index = order.get(i);
            ranked.add(candidates.get(index).withScore(scores[index]));
        }
        return ranked;
    }

    double[] scoreAll(String query, List<String> documents) {
        int batch = documents.size();
        long[][] ids = new long[batch][MAX_LENGTH];
        long[][] mask = new long[batch][MAX_LENGTH];
        long[][] types = new long[batch][MAX_LENGTH];
        int pad = tokenizer.padId();
        for (int row = 0; row < batch; row++) {
            BertWordPieceTokenizer.Encoded encoded = tokenizer.encodePair(query, documents.get(row), MAX_LENGTH);
            java.util.Arrays.fill(ids[row], pad);
            int length = Math.min(MAX_LENGTH, encoded.ids().size());
            for (int column = 0; column < length; column++) {
                ids[row][column] = encoded.ids().get(column);
                mask[row][column] = 1;
                types[row][column] = encoded.typeIds().get(column);
            }
        }
        try {
            return run(ids, mask, types);
        } catch (OrtException ex) {
            throw new IllegalStateException("cross-encoder scoring failed", ex);
        }
    }

    private double[] run(long[][] ids, long[][] mask, long[][] types) throws OrtException {
        Map<String, OnnxTensor> inputs = new HashMap<>();
        try (OnnxTensor idTensor = OnnxTensor.createTensor(environment, ids);
             OnnxTensor maskTensor = OnnxTensor.createTensor(environment, mask);
             OnnxTensor typeTensor = tokenTypeIds == null ? null : OnnxTensor.createTensor(environment, types);
             OrtSession.Result result = runSession(inputs, idTensor, maskTensor, typeTensor)) {
            Object value = result.get(outputName).orElseThrow().getValue();
            return readLogits(value, ids.length);
        }
    }

    private OrtSession.Result runSession(Map<String, OnnxTensor> inputs, OnnxTensor ids, OnnxTensor mask,
                                         OnnxTensor types) throws OrtException {
        inputs.put(inputIds, ids);
        inputs.put(attentionMask, mask);
        if (types != null) {
            inputs.put(tokenTypeIds, types);
        }
        return session.run(inputs);
    }

    private static double[] readLogits(Object value, int batch) {
        double[] scores = new double[batch];
        if (value instanceof float[][] matrix) {
            for (int i = 0; i < batch; i++) {
                scores[i] = matrix[i][0];
            }
            return scores;
        }
        if (value instanceof float[] vector) {
            for (int i = 0; i < batch; i++) {
                scores[i] = vector[i];
            }
            return scores;
        }
        throw new IllegalStateException("Unexpected cross-encoder output: " + value.getClass().getName());
    }

    private static String require(Set<String> names, String name) {
        if (!names.contains(name)) {
            throw new IllegalStateException("ONNX model is missing input " + name + " in " + names);
        }
        return name;
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (OrtException ex) {
            throw new IllegalStateException("could not close the cross-encoder", ex);
        }
    }
}
