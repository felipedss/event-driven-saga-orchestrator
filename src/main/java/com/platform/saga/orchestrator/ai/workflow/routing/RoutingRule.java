package com.platform.saga.orchestrator.ai.workflow.routing;

/** The rule that produced a {@link RoutingDecision}, in evaluation order (ADR-0019 R1–R6). */
public enum RoutingRule {
  STATUS_COMPENSATION,
  STATUS_INVENTORY_FAILED,
  CATEGORY_COMPENSATION_FAILURE,
  CATEGORY_INVENTORY_FAILURE,
  CATEGORY_PAYMENT_FAILURE,
  FALLBACK_GENERAL
}
