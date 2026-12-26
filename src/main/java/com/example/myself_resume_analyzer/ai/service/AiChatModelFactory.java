package com.example.myself_resume_analyzer.ai.service;

import com.example.myself_resume_analyzer.ai.config.AiHttpErrorHandler;
import com.example.myself_resume_analyzer.ai.config.AiProperties;
import com.example.myself_resume_analyzer.ai.crypto.AiKeyCipher;
import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按数据库中的 Provider + Model 动态构建 {@link ChatModel}，并按 modelId 缓存。
 *
 * <p>缓存指纹包含 provider/model 的更新时间与关键参数，管理端写操作会显式失效；
 * 60 秒 TTL 用于多实例部署时的兜底。</p>
 */
@Slf4j
@Service
public class AiChatModelFactory {

    private static final long CACHE_TTL_MS = 60_000L;
    private static final String OLLAMA_PROVIDER_CODE = "ollama";

    @Resource
    private AiProperties aiProperties;

    @Resource
    private AiKeyCipher keyCipher;

    private final Map<Long, CachedModel> cache = new ConcurrentHashMap<>();

    private final RetryTemplate retryTemplate = RetryTemplate.builder()
            .maxAttempts(2)
            .fixedBackoff(500)
            .retryOn(TransientAiException.class)
            .build();

    public ChatModel getChatModel(AiProvider provider, AiModel model) {
        long now = System.currentTimeMillis();
        String fingerprint = fingerprint(provider, model);
        CachedModel cached = cache.get(model.getId());
        if (cached != null && cached.fingerprint().equals(fingerprint) && cached.expireAt() > now) {
            return cached.chatModel();
        }
        ChatModel built = build(provider, model);
        cache.put(model.getId(), new CachedModel(provider.getId(), fingerprint, built, now + CACHE_TTL_MS));
        return built;
    }

    /**
     * 连通性测试等场景使用：每次都新建，不读缓存、不写缓存。
     */
    public ChatModel buildEphemeral(AiProvider provider, AiModel model) {
        return build(provider, model);
    }

    public void evictProvider(Long providerId) {
        if (providerId == null) {
            return;
        }
        cache.entrySet().removeIf(entry -> Objects.equals(entry.getValue().providerId(), providerId));
    }

    public void evictModel(Long modelId) {
        if (modelId != null) {
            cache.remove(modelId);
        }
    }

    public void evictAll() {
        cache.clear();
    }

    private ChatModel build(AiProvider provider, AiModel model) {
        String apiKey = keyCipher.decrypt(provider.getApiKeyEncrypted());
        if (apiKey == null || apiKey.isBlank()) {
            if (OLLAMA_PROVIDER_CODE.equals(provider.getProviderCode())) {
                apiKey = OLLAMA_PROVIDER_CODE;
            } else {
                throw new BusinessException(ResultCode.AI_KEY_MISSING.getCode(),
                        "Provider " + provider.getProviderName() + " 未配置 API Key");
            }
        }

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(aiProperties.getChat().getConnectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(aiProperties.getChat().getReadTimeoutMs()));

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(stripTrailingV1(provider.getBaseUrl()))
                .apiKey(apiKey)
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .responseErrorHandler(new AiHttpErrorHandler())
                .build();


        OpenAiChatOptions.Builder optionsBuilder = OpenAiChatOptions.builder()
                .model(model.getModelName())
                .temperature(model.getTemperature() == null ? 0.7d : model.getTemperature().doubleValue());
        if (model.getMaxTokens() != null) {
            optionsBuilder.maxTokens(model.getMaxTokens());
        }
        if (model.getTopP() != null) {
            optionsBuilder.topP(model.getTopP().doubleValue());
        }

        return OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(optionsBuilder.build())
                .retryTemplate(retryTemplate)
                .build();
    }

    private String fingerprint(AiProvider provider, AiModel model) {
        return provider.getId() + ":" + model.getId() + ":"
                + provider.getUpdateTime() + ":" + model.getUpdateTime() + ":"
                + provider.getBaseUrl() + ":" + provider.getEnabled() + ":"
                + model.getModelName() + ":" + model.getTemperature() + ":"
                + model.getMaxTokens() + ":" + Objects.hashCode(provider.getApiKeyEncrypted());
    }

    /**
     * Spring AI 默认拼接 {@code /v1/chat/completions}；
     * DB 中 base_url 建议以 /v1 结尾，这里统一去掉，避免出现 /v1/v1。
     */
    private String stripTrailingV1(String baseUrl) {
        String url = baseUrl == null ? "" : baseUrl.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        if (url.endsWith("/v1")) {
            url = url.substring(0, url.length() - 3);
        }
        return url;
    }

    private record CachedModel(Long providerId, String fingerprint, ChatModel chatModel, long expireAt) {
    }
}
