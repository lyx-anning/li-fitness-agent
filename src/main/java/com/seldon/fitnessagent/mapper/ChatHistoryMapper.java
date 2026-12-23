package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.ChatConversationRow;
import com.seldon.fitnessagent.model.ChatMessageRow;
import com.seldon.fitnessagent.model.ConversationMeta;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 聊天记忆使用的 MyBatis Mapper。
 *
 * <p>SQL 使用 PostgreSQL 语法。接口方法均使用 @Param 显式命名参数，
 * 避免编译时参数名丢失导致绑定失败。
 */
@Mapper
public interface ChatHistoryMapper {

    @Insert("""
            INSERT INTO chat_conversation (id)
            VALUES (#{conversationId})
            ON CONFLICT (id) DO UPDATE SET updated_at = NOW()
            """)
    int ensureConversation(@Param("conversationId") String conversationId);

    @Insert("""
            <script>
            INSERT INTO chat_message (conversation_id, role, content, token_count)
            VALUES
            <foreach collection="messages" item="m" separator=",">
                (#{m.conversationId}, #{m.role}, #{m.content}, #{m.tokenCount})
            </foreach>
            </script>
            """)
    int insertMessages(@Param("messages") List<ChatMessageRow> messages);

    @Update("""
            UPDATE chat_conversation
            SET updated_at = NOW()
            WHERE id = #{conversationId}
            """)
    int touchConversation(@Param("conversationId") String conversationId);

    @Select("""
            SELECT summary, summary_until_seq AS summaryUntilSeq
            FROM chat_conversation
            WHERE id = #{conversationId}
            """)
    ChatConversationRow selectConversation(@Param("conversationId") String conversationId);

    @Select("""
            SELECT seq, role, content, token_count AS tokenCount
            FROM chat_message
            WHERE conversation_id = #{conversationId}
              AND seq > #{afterSeq}
            ORDER BY seq DESC
            LIMIT #{limit}
            """)
    List<ChatMessageRow> selectRecentAfter(@Param("conversationId") String conversationId,
                                           @Param("afterSeq") long afterSeq,
                                           @Param("limit") int limit);

    @Select("""
            SELECT seq, role, content, token_count AS tokenCount
            FROM chat_message
            WHERE conversation_id = #{conversationId}
              AND seq > #{afterSeq}
              AND seq < #{beforeSeq}
            ORDER BY seq ASC
            LIMIT #{limit}
            """)
    List<ChatMessageRow> selectCandidates(@Param("conversationId") String conversationId,
                                          @Param("afterSeq") long afterSeq,
                                          @Param("beforeSeq") long beforeSeq,
                                          @Param("limit") int limit);

    @Update("""
            UPDATE chat_conversation
            SET summary = #{summary},
                summary_until_seq = #{newUntilSeq},
                summary_updated_at = NOW(),
                updated_at = NOW()
            WHERE id = #{conversationId}
              AND summary_until_seq = #{expectedUntilSeq}
            """)
    int updateSummary(@Param("conversationId") String conversationId,
                      @Param("summary") String summary,
                      @Param("newUntilSeq") long newUntilSeq,
                      @Param("expectedUntilSeq") long expectedUntilSeq);

    @Delete("""
            DELETE FROM chat_conversation
            WHERE id = #{conversationId}
            """)
    int deleteConversation(@Param("conversationId") String conversationId);

    // ===== 对话回显（就地扩展 chat_conversation） =====

    @Insert("""
            INSERT INTO chat_conversation (id, user_id, title, created_at, updated_at)
            VALUES (#{id}, #{userId}, #{title}, NOW(), NOW())
            ON CONFLICT (id) DO UPDATE SET updated_at = NOW()
            """)
    int createConversation(@Param("id") String id,
                           @Param("userId") Long userId,
                           @Param("title") String title);

    @Select("""
            SELECT id, user_id AS userId, title,
                   created_at AS createdAt, updated_at AS updatedAt
            FROM chat_conversation
            WHERE id = #{id}
            """)
    ConversationMeta selectConversationMeta(@Param("id") String id);

    @Select("""
            SELECT id, user_id AS userId, title,
                   created_at AS createdAt, updated_at AS updatedAt
            FROM chat_conversation
            WHERE user_id = #{userId}
            ORDER BY updated_at DESC
            LIMIT #{limit}
            """)
    List<ConversationMeta> selectConversationsByUser(@Param("userId") Long userId,
                                                     @Param("limit") int limit);

    @Update("""
            UPDATE chat_conversation
            SET title = #{title}, updated_at = NOW()
            WHERE id = #{id} AND (title IS NULL OR title = '')
            """)
    int updateTitleIfAbsent(@Param("id") String id, @Param("title") String title);

    @Select("""
            SELECT seq, conversation_id AS conversationId, role, content,
                   token_count AS tokenCount
            FROM chat_message
            WHERE conversation_id = #{conversationId}
            ORDER BY seq ASC
            LIMIT #{limit}
            """)
    List<ChatMessageRow> selectMessagesAsc(@Param("conversationId") String conversationId,
                                           @Param("limit") int limit);

    @Delete("""
            DELETE FROM chat_message
            WHERE conversation_id = #{conversationId}
            """)
    int deleteMessages(@Param("conversationId") String conversationId);
}
