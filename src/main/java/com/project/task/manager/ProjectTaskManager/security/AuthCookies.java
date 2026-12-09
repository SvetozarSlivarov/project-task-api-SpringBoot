package com.project.task.manager.ProjectTaskManager.security;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class AuthCookies {
    private final boolean secure;

    public AuthCookies(@Value("${app.cookies.secure:true}") boolean secure) {
        this.secure = secure;
    }

    public void set(HttpServletResponse response, String name, String value, long maxAge) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(name, value)
                .httpOnly(true).secure(secure).sameSite("Lax").path("/").maxAge(maxAge).build().toString());
    }

    public void clear(HttpServletResponse response) {
        set(response, "access_token", "", 0);
        set(response, "refresh_token", "", 0);
    }
}
