package com.expensebot.conversation.infrastructure.persistence;

import com.expensebot.accounts.Channel;
import com.expensebot.conversation.application.PendingCorrectionRepository;
import com.expensebot.conversation.domain.PendingCorrection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PendingCorrectionPersistenceAdapter implements PendingCorrectionRepository {
    private final JdbcClient jdbcClient;

    public PendingCorrectionPersistenceAdapter(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    // One statement replaces the conversation's previous correction, as for pending_clarification: no "find, then
    // insert or update" race.
    @Override
    public void save(PendingCorrection correction) {
        jdbcClient
                .sql("INSERT INTO pending_correction (user_id, channel, amount, description, category_id, "
                        + "candidate_ids, options, expires_at) "
                        + "VALUES (:userId, :channel, :amount, :description, :categoryId, :candidateIds, :options, "
                        + ":expiresAt) "
                        + "ON CONFLICT (user_id, channel) DO UPDATE SET "
                        + "amount = EXCLUDED.amount, description = EXCLUDED.description, "
                        + "category_id = EXCLUDED.category_id, candidate_ids = EXCLUDED.candidate_ids, "
                        + "options = EXCLUDED.options, expires_at = EXCLUDED.expires_at, updated_at = now()")
                .param("userId", correction.getUserId())
                .param("channel", correction.getChannel().name())
                .param("amount", correction.getAmount())
                .param("description", correction.getDescription())
                .param("categoryId", correction.getCategoryId())
                .param("candidateIds", correction.getCandidateIds().toArray(UUID[]::new))
                .param("options", correction.getOptions())
                .param("expiresAt", Timestamp.from(correction.getExpiresAt()))
                .update();
    }

    @Override
    public Optional<PendingCorrection> find(UUID userId, Channel channel) {
        return jdbcClient
                .sql("SELECT * FROM pending_correction WHERE user_id = :userId AND channel = :channel")
                .param("userId", userId)
                .param("channel", channel.name())
                .query((rs, rowNum) -> restore(rs))
                .optional();
    }

    @Override
    public void delete(UUID userId, Channel channel) {
        jdbcClient
                .sql("DELETE FROM pending_correction WHERE user_id = :userId AND channel = :channel")
                .param("userId", userId)
                .param("channel", channel.name())
                .update();
    }

    private static PendingCorrection restore(ResultSet rs) throws SQLException {
        return PendingCorrection.restore(
                rs.getObject("user_id", UUID.class),
                Channel.valueOf(rs.getString("channel")),
                rs.getBigDecimal("amount"),
                rs.getString("description"),
                rs.getObject("category_id", UUID.class),
                candidateIds(rs.getArray("candidate_ids")),
                rs.getString("options"),
                rs.getTimestamp("expires_at").toInstant());
    }

    private static List<UUID> candidateIds(Array array) throws SQLException {
        try {
            return List.of((UUID[]) array.getArray());
        } finally {
            array.free();
        }
    }
}
