package com.smart.ai.llm;

/**
 * LLM 单次调用结果。
 *
 * 用状态码而不是 null / 异常来表达失败原因，便于统计降级率并在报告里区分
 * 「LLM 正常」「LLM 超时降级」「LLM 拒答降级」等场景。
 */
public record LlmResult(Status status, String answer, long elapsedMs, String detail) {

    public enum Status {
        /** 成功拿到可用回答 */
        OK,
        /** 配置里关掉了 LLM 通道 */
        DISABLED,
        /** 缺少 baseUrl / model / apiKey，无法调用 */
        NOT_CONFIGURED,
        /** 请求超时 */
        TIMEOUT,
        /** HTTP 非 2xx（401 密钥无效、402 余额不足、429 限流等） */
        HTTP_ERROR,
        /** 响应结构不符合预期，解析失败 */
        PARSE_ERROR,
        /** 模型明确表示知识库中没有依据 */
        NO_ANSWER,
        /** 网络异常等其他错误 */
        ERROR
    }

    public boolean isOk() {
        return status == Status.OK;
    }

    public static LlmResult ok(String answer, long elapsedMs) {
        return new LlmResult(Status.OK, answer, elapsedMs, null);
    }

    public static LlmResult fail(Status status, long elapsedMs, String detail) {
        return new LlmResult(status, null, elapsedMs, detail);
    }
}
