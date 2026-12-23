package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

/**
 * A fact a specialized analysis may be given and may cite. The enum name is also the label the fact
 * carries in the prompt, so a citation in {@code evidenceUsed} is checkable against exactly what
 * the model was shown.
 */
public enum EvidenceField {
  SAGA_STATUS,
  REACHED_PHASES,
  CANCELLATION_REASON,
  PRODUCT_ID,
  QUANTITY,
  CREATED_AT,
  UPDATED_AT,
  EXECUTION_NARRATIVE,
  FAILURE_CATEGORY,
  EXECUTION_ASSESSMENT
}
