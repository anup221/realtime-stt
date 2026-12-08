package com.procucev.realtime_stt;

import com.procucev.realtime_stt.dto.TranscriptionRequest;
import com.procucev.realtime_stt.dto.TranscriptionResponse;
import com.procucev.realtime_stt.exception.ResourceNotFoundException;
import com.procucev.realtime_stt.model.Transcription;
import com.procucev.realtime_stt.model.TranscriptionStatus;
import com.procucev.realtime_stt.repository.TranscriptionRepository;
import com.procucev.realtime_stt.service.TranscriptionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TranscriptionServiceTest {

    @Mock
    private TranscriptionRepository repository;

    @InjectMocks
    private TranscriptionService service;

    @Test
    void createManualDerivesTitleWhenBlank() {
        when(repository.save(any(Transcription.class))).thenAnswer(inv -> {
            Transcription saved = inv.getArgument(0);
            saved.setId(1L);
            return saved;
        });

        TranscriptionResponse result = service.createManual(
                new TranscriptionRequest("", "Namaste team, aaj sprint review hai.", null, 12));

        assertThat(result.id()).isEqualTo(1L);
        assertThat(result.title()).isEqualTo("Namaste team, aaj sprint review hai.");
        assertThat(result.languages()).isEqualTo("Hindi + English");
        assertThat(result.source()).isEqualTo("MANUAL");
        assertThat(result.status()).isEqualTo(TranscriptionStatus.COMPLETED);
    }

    @Test
    void listAllDelegatesSearchWhenQueryPresent() {
        Transcription item = new Transcription();
        item.setId(2L);
        item.setTitle("Hinglish Call");
        item.setContent("Kal subah deployment karenge");
        item.setLanguages("Hindi + English");
        when(repository.search("deployment")).thenReturn(List.of(item));

        List<TranscriptionResponse> results = service.listAll("  deployment ");

        assertThat(results).hasSize(1);
        assertThat(results.get(0).title()).isEqualTo("Hinglish Call");
        verify(repository).search("deployment");
    }

    @Test
    void getOneThrowsWhenMissing() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getOne(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");
    }
}
