import http from "k6/http";
import { check } from "k6";

const BASE = __ENV.BASE_URL || "http://127.0.0.1:8090";
const BYPASS = __ENV.BYPASS || "false";

export const options = {
  scenarios: {
    warmup: {
      executor: "constant-vus",
      vus: 4,
      duration: "5s",
      exec: "hit",
    },
    measure: {
      executor: "constant-vus",
      vus: 20,
      duration: "20s",
      startTime: "6s",
      exec: "hit",
    },
  },
  thresholds: {
    http_req_failed: ["rate<0.05"],
  },
};

export function hit() {
  const response = http.get(
    `${BASE}/api/summary?from=2025-01-01&to=2025-12-31&bypassCache=${BYPASS}`,
  );
  check(response, {
    "status 200": (res) => res.status === 200,
  });
}

export function handleSummary(data) {
  const metric = data.metrics["http_req_duration{scenario:measure}"] || data.metrics.http_req_duration;
  const body = {
    bypassCache: BYPASS === "true",
    requests: data.metrics.http_reqs.values.count,
    failed: data.metrics.http_req_failed.values.rate,
    avgMs: metric.values.avg,
    medianMs: metric.values.med,
    p95Ms: metric.values["p(95)"],
    p99Ms: metric.values["p(99)"],
    metric: metric === data.metrics.http_req_duration ? "http_req_duration" : "http_req_duration{scenario:measure}",
  };
  return {
    stdout: JSON.stringify(body, null, 2) + "\n",
  };
}
