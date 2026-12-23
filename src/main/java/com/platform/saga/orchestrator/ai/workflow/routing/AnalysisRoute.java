package com.platform.saga.orchestrator.ai.workflow.routing;

/** Which specialized analysis runs after Failure Classification — exactly one per analysis. */
public enum AnalysisRoute {
  INVENTORY,
  PAYMENT,
  COMPENSATION,
  GENERAL
}
