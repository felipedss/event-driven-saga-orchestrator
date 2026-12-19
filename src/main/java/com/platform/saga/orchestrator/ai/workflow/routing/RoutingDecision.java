package com.platform.saga.orchestrator.ai.workflow.routing;

import java.util.List;

/**
 * {@code notes} records disagreements between the persisted status and the model-produced category,
 * and — for every {@link RoutingRule#FALLBACK_GENERAL} decision — why no specialized route applied.
 * Never {@code null}.
 */
public record RoutingDecision(AnalysisRoute route, RoutingRule rule, List<String> notes) {}
