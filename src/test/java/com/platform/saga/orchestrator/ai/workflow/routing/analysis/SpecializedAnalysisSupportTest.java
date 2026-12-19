package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.saga.orchestrator.ai.model.SagaSnapshot;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SpecializedAnalysisSupportTest {

  private static final Set<EvidenceField> PROVIDED =
      EnumSet.of(
          EvidenceField.CANCELLATION_REASON, EvidenceField.SAGA_STATUS, EvidenceField.QUANTITY);

  @Test
  void renderEvidence_listsProvidedFieldsInDeclarationOrder() {
    String rendered =
        SpecializedAnalysisSupport.renderEvidence(
            PROVIDED, SpecializedAnalysisStageTestBase.input());

    assertThat(rendered)
        .isEqualTo(
            "Evidence:\nSAGA_STATUS: CANCELLED\nCANCELLATION_REASON: Insufficient stock\n"
                + "QUANTITY: 3\n");
  }

  @Test
  void renderEvidence_rendersMissingCancellationReasonAsNone() {
    SpecializedAnalysisInput base = SpecializedAnalysisStageTestBase.input();
    SagaSnapshot saga = base.saga();
    SpecializedAnalysisInput input =
        new SpecializedAnalysisInput(
            new SagaSnapshot(
                saga.sagaId(),
                saga.orderId(),
                saga.productId(),
                saga.quantity(),
                saga.status(),
                null,
                saga.createdAt(),
                saga.updatedAt(),
                saga.reachedPhases()),
            base.executionAnalysis(),
            base.failureClassification(),
            base.routing());

    assertThat(SpecializedAnalysisSupport.renderEvidence(PROVIDED, input))
        .contains("CANCELLATION_REASON: none");
  }

  @Test
  void validate_acceptsValidOutput() {
    assertThat(SpecializedAnalysisSupport.validate(PROVIDED, output("summary", 0.5, List.of("x"))))
        .isNull();
  }

  @Test
  void validate_rejectsBlankSummary() {
    assertThat(SpecializedAnalysisSupport.validate(PROVIDED, output(" ", 0.5, List.of("x"))))
        .contains("summary");
  }

  @Test
  void validate_rejectsNegativeConfidence() {
    assertThat(SpecializedAnalysisSupport.validate(PROVIDED, output("s", -0.1, List.of("x"))))
        .contains("confidence");
  }

  @Test
  void validate_rejectsNullUnverifiableAspects() {
    assertThat(SpecializedAnalysisSupport.validate(PROVIDED, output("s", 0.5, null)))
        .contains("unverifiableAspects");
  }

  @Test
  void validate_rejectsNullHypothesesAndManualChecks_butAllowsEmpty() {
    SpecializedAnalysisOutput nullHypotheses =
        new SpecializedAnalysisOutput(
            "s", List.of(EvidenceField.SAGA_STATUS), null, List.of("x"), List.of(), 0.5);
    SpecializedAnalysisOutput nullChecks =
        new SpecializedAnalysisOutput(
            "s", List.of(EvidenceField.SAGA_STATUS), List.of(), List.of("x"), null, 0.5);

    assertThat(SpecializedAnalysisSupport.validate(PROVIDED, nullHypotheses))
        .contains("hypotheses");
    assertThat(SpecializedAnalysisSupport.validate(PROVIDED, nullChecks)).contains("manualChecks");
  }

  private static SpecializedAnalysisOutput output(
      String summary, double confidence, List<String> unverifiable) {
    return new SpecializedAnalysisOutput(
        summary,
        List.of(EvidenceField.SAGA_STATUS),
        List.of(),
        unverifiable,
        List.of(),
        confidence);
  }
}
