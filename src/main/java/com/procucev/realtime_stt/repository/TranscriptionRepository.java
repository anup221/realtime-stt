package com.procucev.realtime_stt.repository;

import com.procucev.realtime_stt.model.Transcription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TranscriptionRepository extends JpaRepository<Transcription, Long> {

    List<Transcription> findAllByOrderByCreatedAtDesc();

    @Query("""
            SELECT t FROM Transcription t
            WHERE LOWER(t.title) LIKE LOWER(CONCAT('%', :query, '%'))
               OR LOWER(t.content) LIKE LOWER(CONCAT('%', :query, '%'))
               OR LOWER(t.languages) LIKE LOWER(CONCAT('%', :query, '%'))
            ORDER BY t.createdAt DESC
            """)
    List<Transcription> search(@Param("query") String query);
}
