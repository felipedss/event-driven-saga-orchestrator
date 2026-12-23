package com.platform.saga.orchestrator.ai.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.platform.saga.orchestrator.ai.controller.dto.SagaAnalysisResponse;
import com.platform.saga.orchestrator.ai.controller.dto.StageSummary;
import com.platform.saga.orchestrator.ai.exception.SagaNotFoundException;
import com.platform.saga.orchestrator.ai.service.SagaAnalyzerService;
import com.platform.saga.orchestrator.ai.workflow.routing.AnalysisRoute;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingDecision;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingRule;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.EvidenceField;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.SpecializedAnalysisOutput;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class AiSagaAnalyzerControllerTest {

  @Mock private SagaAnalyzerService sagaAnalyzerService;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(new AiSagaAnalyzerController(sagaAnalyzerService))
            .setControllerAdvice(new AiAnalyzerExceptionHandler())
            .build();
  }

  @Test
  void analyze_returns200WithRoutingAndSpecializedAnalysis_whenAllStagesSucceed() throws Exception {
    UUID sagaId = UUID.randomUUID();
    SagaAnalysisResponse response =
        new SagaAnalysisResponse(
            UUID.randomUUID(),
            true,
            null,
            null,
            new RoutingDecision(
                AnalysisRoute.PAYMENT, RoutingRule.CATEGORY_PAYMENT_FAILURE, List.of()),
            new SpecializedAnalysisOutput(
                "Payment was likely declined.",
                List.of(EvidenceField.CANCELLATION_REASON),
                List.of("card declined"),
                List.of("compensation outcome is not persisted"),
                List.of("check payment service logs for orderId"),
                0.7),
            List.of());
    when(sagaAnalyzerService.analyze(sagaId)).thenReturn(response);

    mockMvc
        .perform(post("/ai/sagas/{sagaId}/analyze", sagaId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.complete").value(true))
        .andExpect(jsonPath("$.routing.route").value("PAYMENT"))
        .andExpect(jsonPath("$.routing.rule").value("CATEGORY_PAYMENT_FAILURE"))
        .andExpect(jsonPath("$.specializedAnalysis.summary").value("Payment was likely declined."))
        .andExpect(jsonPath("$.specializedAnalysis.evidenceUsed[0]").value("CANCELLATION_REASON"));
  }

  @Test
  void analyze_returns200WithIncompleteAndNoRouting_whenClassificationFails() throws Exception {
    UUID sagaId = UUID.randomUUID();
    SagaAnalysisResponse response =
        new SagaAnalysisResponse(
            UUID.randomUUID(),
            false,
            null,
            null,
            null,
            null,
            List.of(
                new StageSummary("FAILURE_CLASSIFICATION", "PROVIDER_ERROR", "boom", null, null)));
    when(sagaAnalyzerService.analyze(sagaId)).thenReturn(response);

    mockMvc
        .perform(post("/ai/sagas/{sagaId}/analyze", sagaId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.complete").value(false))
        .andExpect(jsonPath("$.routing").isEmpty())
        .andExpect(jsonPath("$.specializedAnalysis").isEmpty());
  }

  @Test
  void analyze_returns404_whenSagaNotFound() throws Exception {
    UUID sagaId = UUID.randomUUID();
    when(sagaAnalyzerService.analyze(sagaId)).thenThrow(new SagaNotFoundException(sagaId));

    mockMvc.perform(post("/ai/sagas/{sagaId}/analyze", sagaId)).andExpect(status().isNotFound());
  }

  @Test
  void analyze_returns502_onUnexpectedError() throws Exception {
    UUID sagaId = UUID.randomUUID();
    when(sagaAnalyzerService.analyze(sagaId)).thenThrow(new RuntimeException("unexpected"));

    mockMvc.perform(post("/ai/sagas/{sagaId}/analyze", sagaId)).andExpect(status().isBadGateway());
  }
}
