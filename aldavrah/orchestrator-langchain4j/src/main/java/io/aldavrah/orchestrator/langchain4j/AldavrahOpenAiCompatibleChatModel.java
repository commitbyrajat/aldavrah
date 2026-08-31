package io.aldavrah.orchestrator.langchain4j;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.observability.AldavrahMicrometer;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

public final class AldavrahOpenAiCompatibleChatModel implements AldavrahChatModel {
    private final ChatModel chatModel;

    private AldavrahOpenAiCompatibleChatModel(ChatModel chatModel) {
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel");
    }

    public static AldavrahOpenAiCompatibleChatModel create(AldavrahProperties.Llm properties) {
        return create(new AldavrahProperties(
                null,
                null,
                properties,
                null,
                null,
                null,
                null,
                null));
    }

    public static AldavrahOpenAiCompatibleChatModel create(AldavrahProperties properties) {
        AldavrahProperties.Llm llm = properties.llm();
        llm.requireConfigured();
        var builder = OpenAiChatModel.builder()
                .baseUrl(llm.apiHost())
                .apiKey(llm.apiKey())
                .modelName(llm.model())
                .timeout(Duration.ofSeconds(60))
                .maxRetries(0)
                .customHeaders(AldavrahTelemetry::currentTraceContext)
                .logRequests(llm.logRequests())
                .logResponses(llm.logResponses());
        var listeners = AldavrahMicrometer.chatModelListeners(properties);
        if (!listeners.isEmpty()) {
            builder.listeners(listeners);
        }
        ChatModel model = builder.build();
        return new AldavrahOpenAiCompatibleChatModel(model);
    }

    @Override
    public String chat(String prompt) {
        return chatModel.chat(prompt);
    }

    public ChatModel chatModel() {
        return chatModel;
    }

    public ChatResponse chat(List<ChatMessage> messages, List<ToolSpecification> toolSpecifications) {
        ChatRequest.Builder builder = ChatRequest.builder().messages(messages);
        if (toolSpecifications != null && !toolSpecifications.isEmpty()) {
            builder.toolSpecifications(toolSpecifications);
        }
        return chatModel.chat(builder.build());
    }

    public ChatResponse chat(String prompt, List<ToolSpecification> toolSpecifications) {
        return chat(List.of(UserMessage.from(prompt)), toolSpecifications);
    }
}
