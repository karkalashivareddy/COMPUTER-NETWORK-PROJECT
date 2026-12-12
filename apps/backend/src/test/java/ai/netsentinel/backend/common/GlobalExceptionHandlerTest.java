package ai.netsentinel.backend.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import ai.netsentinel.backend.telemetry.TelemetryDtos;

class GlobalExceptionHandlerTest {

    @Test
    void methodAuthorizationDenialIsForbiddenAndDoesNotExposeDetails() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        var response = handler.accessDenied(new AccessDeniedException("internal authorization detail"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().code()).isEqualTo("FORBIDDEN");
        assertThat(response.getBody().message()).isEqualTo("You do not have permission to perform this action.");
        assertThat(response.getBody().message()).doesNotContain("internal authorization detail");
    }

    @Test
    void malformedJsonAndConstructorValidationFailuresAreClientErrors() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        HttpMessageNotReadableException exception = new HttpMessageNotReadableException(
                "Request body is invalid", new MockHttpInputMessage(new byte[0]));

        var response = handler.unreadableRequest(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().code()).isEqualTo("MALFORMED_REQUEST");
        assertThat(response.getBody().message()).isEqualTo("Request body could not be parsed.");
    }

    @Test
    void measurementConstructorFailureDuringJsonBindingReturns400() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new MeasurementRequestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        var response = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/measurements")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"deviceId\":\"dev1\",\"metric\":\"latency_ms\",\"value\":1000000000001,"
                        + "\"unit\":\"ms\",\"mode\":\"REPLAY\"}"))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("MALFORMED_REQUEST")
                .doesNotContain("1000000000001");
    }

    @RestController
    static class MeasurementRequestController {
        @PostMapping("/measurements")
        void accept(@RequestBody TelemetryDtos.MeasurementRequest request) {
        }
    }
}
