package io.aldavrah.orchestrator.memory;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageJsonCodec;
import dev.langchain4j.data.message.JacksonChatMessageJsonCodec;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

public final class AldavrahPostgresChatMemoryStore implements ChatMemoryStore {
    private final DataSource dataSource;
    private final ChatMessageJsonCodec codec;

    public AldavrahPostgresChatMemoryStore(DataSource dataSource) {
        this(dataSource, new JacksonChatMessageJsonCodec());
    }

    public AldavrahPostgresChatMemoryStore(DataSource dataSource, ChatMessageJsonCodec codec) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        this.codec = Objects.requireNonNull(codec, "codec");
    }

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        String sql = "select messages_json from agent_memory_threads where memory_id = ?";
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, memoryId(memoryId));
            try (var resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return List.of();
                }
                return codec.messagesFromJson(resultSet.getString("messages_json"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load Aldavrah agent memory " + memoryId, e);
        }
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        String sql = """
                insert into agent_memory_threads (memory_id, messages_json)
                values (?, ?::jsonb)
                on conflict (memory_id)
                do update set messages_json = excluded.messages_json, updated_at = now()
                """;
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, memoryId(memoryId));
            statement.setString(2, codec.messagesToJson(List.copyOf(messages)));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to update Aldavrah agent memory " + memoryId, e);
        }
    }

    @Override
    public void deleteMessages(Object memoryId) {
        String sql = "delete from agent_memory_threads where memory_id = ?";
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, memoryId(memoryId));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to delete Aldavrah agent memory " + memoryId, e);
        }
    }

    private static String memoryId(Object memoryId) {
        if (memoryId == null || memoryId.toString().isBlank()) {
            throw new IllegalArgumentException("memoryId is required");
        }
        return memoryId.toString();
    }
}
