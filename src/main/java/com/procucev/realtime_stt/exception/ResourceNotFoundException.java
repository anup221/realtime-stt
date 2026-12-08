package com.procucev.realtime_stt.exception;

public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(Long id) {
        super("Transcription record with id " + id + " was not found");
    }
}
