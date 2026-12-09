package com.project.task.manager.ProjectTaskManager.web.validation;

import com.project.task.manager.ProjectTaskManager.web.error.ApiException;

import org.springframework.http.HttpStatus;

public final class VersionPrecondition {
    private VersionPrecondition() {
    }

    public static void requireMatch(String value, long version) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "PRECONDITION_REQUIRED", "Send If-Match with the quoted resource version");
        }
        if (!value.matches("\"[0-9]+\"")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "If-Match must contain one quoted numeric version");
        }
        if (!value.equals("\"" + version + "\"")) {
            throw new ApiException(HttpStatus.PRECONDITION_FAILED, "PRECONDITION_FAILED", "Resource changed; reload before editing");
        }
    }
}
