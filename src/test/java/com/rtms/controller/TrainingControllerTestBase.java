package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.config.security.AuthUser;
import com.rtms.entity.User;
import com.rtms.service.TrainingTestBase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * Nền cho test controller Flow 02: gọi API thật qua MockMvc, đăng nhập bằng AuthUser dựng sẵn (không qua JWT)
 * để dữ liệu và request cùng nằm trong transaction của test và tự huỷ sau mỗi test.
 */
@AutoConfigureMockMvc
public abstract class TrainingControllerTestBase extends TrainingTestBase {

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;

    protected RequestPostProcessor as(User u) {
        AuthUser principal = auth(u);
        return authentication(new UsernamePasswordAuthenticationToken(principal, null, principal.authorities()));
    }

    protected MockHttpServletRequestBuilder withBody(MockHttpServletRequestBuilder builder, Object body) throws Exception {
        return builder.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }
}
