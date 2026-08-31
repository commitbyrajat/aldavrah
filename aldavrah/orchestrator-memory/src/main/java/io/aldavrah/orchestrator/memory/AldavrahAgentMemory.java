package io.aldavrah.orchestrator.memory;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class AldavrahAgentMemory {
    private final ChatMemoryStore store;
    private final int maxMessages;

    public AldavrahAgentMemory(ChatMemoryStore store) {
        this(store, 12);
    }

    public AldavrahAgentMemory(ChatMemoryStore store, int maxMessages) {
        this.store = Objects.requireNonNull(store, "store");
        if (maxMessages < 2) {
            throw new IllegalArgumentException("maxMessages must be at least 2");
        }
        this.maxMessages = maxMessages;
    }

    public List<ChatMessage> load(String memoryId) {
        return List.copyOf(store.getMessages(memoryId));
    }

    public void appendTurn(String memoryId, String userText, String aiText) {
        List<ChatMessage> messages = new ArrayList<>(store.getMessages(memoryId));
        messages.add(UserMessage.from(userText));
        messages.add(AiMessage.from(aiText));
        if (messages.size() > maxMessages) {
            messages = new ArrayList<>(messages.subList(messages.size() - maxMessages, messages.size()));
        }
        store.updateMessages(memoryId, messages);
    }

    public static String render(List<ChatMessage> messages) {
        if (messages.isEmpty()) {
            return "No prior memory.";
        }
        List<String> lines = new ArrayList<>();
        for (ChatMessage message : messages) {
            switch (message.type()) {
                case USER -> lines.add("USER: " + ((UserMessage) message).singleText());
                case AI -> lines.add("AI: " + ((AiMessage) message).text());
                default -> lines.add(message.type() + ": " + message);
            }
        }
        return String.join("\n", lines);
    }
}
