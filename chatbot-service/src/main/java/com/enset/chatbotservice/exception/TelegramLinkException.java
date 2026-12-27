package com.enset.chatbotservice.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class TelegramLinkException extends RuntimeException {

    private final TelegramLinkErrorCode errorCode;
    private final HttpStatus status;

    public TelegramLinkException(TelegramLinkErrorCode errorCode, HttpStatus status, String message) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
    }
}
