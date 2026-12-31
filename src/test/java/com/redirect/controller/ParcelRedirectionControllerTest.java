package com.redirect.controller;

import com.redirect.dto.PickupPointDto;
import com.redirect.dto.ReceiptDto;
import com.redirect.entity.ParcelStatus;
import com.redirect.exceptions.IdempotencyKeyConflictException;
import com.redirect.exceptions.ParcelNotEligibleException;
import com.redirect.exceptions.ParcelNotFoundException;
import com.redirect.exceptions.PointFullException;
import com.redirect.exceptions.PointNotEligibleException;
import com.redirect.exceptions.PointNotFoundException;
import com.redirect.service.ParcelRedirectionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ParcelRedirectionController.class)
class ParcelRedirectionControllerTest {

    private static final String POINTS_URL = "/api/v1/parcels/P1/pickup-points";
    private static final String REDIRECTIONS_URL = "/api/v1/parcels/P1/redirections";
    private static final String VALID_BODY = "{\"pointId\": \"B\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ParcelRedirectionService service;

    @Test
    void searchReturns200WithPoints() throws Exception {
        when(service.findOptions("U1", "P1")).thenReturn(List.of(new PickupPointDto("A", 800, 5000, 1)));

        mockMvc.perform(get(POINTS_URL).header("X-Caller-Id", "U1"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id": "A", "meters": 800, "maxGrams": 5000, "slots": 1}]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void confirmationReturns201WithReceipt() throws Exception {
        UUID confirmationId = UUID.fromString("0b0c6a52-6d0c-4c0e-9f0e-3f1f6f0f2a11");
        when(service.confirm("U1", "P1", "B", "key")).thenReturn(new ReceiptDto(confirmationId, "P1", "B"));

        mockMvc.perform(redirection(VALID_BODY).header("X-Caller-Id", "U1").header("Idempotency-Key", "key"))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        {"confirmationId": "0b0c6a52-6d0c-4c0e-9f0e-3f1f6f0f2a11", "parcelId": "P1", "pointId": "B"}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void missingHeaderReturns400() throws Exception {
        mockMvc.perform(get(POINTS_URL)).andExpect(error(400, "INVALID_REQUEST"));
        mockMvc.perform(redirection(VALID_BODY).header("Idempotency-Key", "key")).andExpect(error(400, "INVALID_REQUEST"));
        mockMvc.perform(redirection(VALID_BODY).header("X-Caller-Id", "U1")).andExpect(error(400, "INVALID_REQUEST"));

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void blankHeaderReturns400(String blank) throws Exception {
        mockMvc.perform(get(POINTS_URL).header("X-Caller-Id", blank)).andExpect(error(400, "INVALID_REQUEST"));
        mockMvc.perform(redirection(VALID_BODY).header("X-Caller-Id", blank).header("Idempotency-Key", "key"))
                .andExpect(error(400, "INVALID_REQUEST"));
        mockMvc.perform(redirection(VALID_BODY).header("X-Caller-Id", "U1").header("Idempotency-Key", blank))
                .andExpect(error(400, "INVALID_REQUEST"));

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "{}", "{\"pointId\": null}", "{\"pointId\": \"  \"}"})
    void invalidBodyReturns400(String body) throws Exception {
        mockMvc.perform(redirection(body).header("X-Caller-Id", "U1").header("Idempotency-Key", "key"))
                .andExpect(error(400, "INVALID_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void validationErrorNamesTheInvalidHeaderAndField() throws Exception {
        mockMvc.perform(redirection("{}").header("X-Caller-Id", " ").header("Idempotency-Key", "key"))
                .andExpect(error(400, "INVALID_REQUEST"))
                .andExpect(jsonPath("$.detail")
                        .value("X-Caller-Id header must not be blank; pointId must not be blank"));
    }

    @ParameterizedTest
    @MethodSource("businessErrors")
    void businessErrorReturnsItsStatusAndCode(RuntimeException exception, int status, String code) throws Exception {
        when(service.confirm("U1", "P1", "B", "key")).thenThrow(exception);

        mockMvc.perform(validRedirection())
                .andExpect(error(status, code))
                .andExpect(jsonPath("$.detail").value(exception.getMessage()));
    }

    static Stream<Arguments> businessErrors() {
        return Stream.of(
                arguments(new ParcelNotFoundException(), 404, "PARCEL_NOT_FOUND"),
                arguments(new ParcelNotEligibleException("P1", ParcelStatus.DELIVERED), 409, "PARCEL_NOT_ELIGIBLE"),
                arguments(new IdempotencyKeyConflictException(), 409, "IDEMPOTENCY_KEY_CONFLICT"),
                arguments(new PointFullException("B", null), 409, "POINT_FULL"),
                arguments(new PointNotFoundException("B"), 422, "POINT_NOT_FOUND"),
                arguments(new PointNotEligibleException("B", "P1"), 422, "POINT_NOT_ELIGIBLE"));
    }

    @Test
    void searchErrorReturnsItsStatusAndCode() throws Exception {
        when(service.findOptions("U1", "P1")).thenThrow(new ParcelNotFoundException());

        mockMvc.perform(get(POINTS_URL).header("X-Caller-Id", "U1")).andExpect(error(404, "PARCEL_NOT_FOUND"));
    }

    @Test
    void fullPointReturnsSuggestion() throws Exception {
        when(service.confirm("U1", "P1", "B", "key"))
                .thenThrow(new PointFullException("B", new PickupPointDto("A", 800, 5000, 1)));

        mockMvc.perform(validRedirection())
                .andExpect(error(409, "POINT_FULL"))
                .andExpect(content().json("""
                        {"suggestion": {"id": "A", "meters": 800, "maxGrams": 5000, "slots": 1}}
                        """));
    }

    @Test
    void fullPointWithoutAlternativesReturnsExplicitNullSuggestion() throws Exception {
        when(service.confirm("U1", "P1", "B", "key")).thenThrow(new PointFullException("B", null));

        mockMvc.perform(validRedirection())
                .andExpect(error(409, "POINT_FULL"))
                .andExpect(jsonPath("$", hasKey("suggestion")))
                .andExpect(jsonPath("$.suggestion").value(nullValue()));
    }

    @Test
    void unexpectedFailureReturns500WithoutInternalDetails() throws Exception {
        when(service.confirm("U1", "P1", "B", "key")).thenThrow(new IllegalStateException("secret"));

        mockMvc.perform(validRedirection())
                .andExpect(error(500, "INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred."));
    }

    @Test
    void unsupportedAcceptHeaderReturns406WithoutCallingTheService() throws Exception {
        when(service.confirm("U1", "P1", "B", "key")).thenReturn(new ReceiptDto(UUID.randomUUID(), "P1", "B"));

        mockMvc.perform(validRedirection().accept("text/csv")).andExpect(error(406, "NOT_ACCEPTABLE"));

        verify(service, never()).confirm(any(), any(), any(), any());
    }

    @Test
    void requestThatMatchesNoEndpointReturnsItsStatusAndCode() throws Exception {
        mockMvc.perform(get("/unknown")).andExpect(error(404, "RESOURCE_NOT_FOUND"));
        mockMvc.perform(put(REDIRECTIONS_URL)).andExpect(error(405, "METHOD_NOT_ALLOWED"));
        mockMvc.perform(validRedirection().contentType(MediaType.TEXT_PLAIN))
                .andExpect(error(415, "UNSUPPORTED_MEDIA_TYPE"));

        verifyNoInteractions(service);
    }

    private static ResultMatcher error(int status, String code) {
        return ResultMatcher.matchAll(
                status().is(status),
                content().contentType(MediaType.APPLICATION_PROBLEM_JSON),
                jsonPath("$.code").value(code));
    }

    private static MockHttpServletRequestBuilder validRedirection() {
        return redirection(VALID_BODY).header("X-Caller-Id", "U1").header("Idempotency-Key", "key");
    }

    private static MockHttpServletRequestBuilder redirection(String body) {
        return post(REDIRECTIONS_URL).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
