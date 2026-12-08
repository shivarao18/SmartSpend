package com.smartspend.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import org.junit.jupiter.api.Test;

class BertWordPieceTokenizerTest {

    @Test
    void pairEncodingWrapsQueryAndDocumentWithSpecialTokens() throws Exception {
        try (InputStream tokenizerJson = getClass().getClassLoader().getResourceAsStream("reranker/tokenizer.json")) {
            BertWordPieceTokenizer tokenizer = new BertWordPieceTokenizer(tokenizerJson);
            BertWordPieceTokenizer.Encoded encoded = tokenizer.encodePair("dining", "march rent", 16);
            assertThat(encoded.ids()).startsWith(101);
            assertThat(encoded.ids()).contains(102);
            assertThat(encoded.ids()).hasSizeLessThanOrEqualTo(16);
            assertThat(encoded.typeIds()).hasSameSizeAs(encoded.ids());
            assertThat(encoded.typeIds().get(0)).isZero();
            assertThat(encoded.typeIds().get(encoded.typeIds().size() - 1)).isEqualTo(1);
        }
    }

    @Test
    void lowercasesAndSplitsPunctuationBeforeWordPiece() {
        assertThat(BertWordPieceTokenizer.normalize("Dining, March!")).containsExactly("dining", ",", "march", "!");
    }
}
