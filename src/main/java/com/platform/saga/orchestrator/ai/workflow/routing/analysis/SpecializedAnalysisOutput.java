package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import static com.platform.saga.orchestrator.ai.provider.JsonSchemaSupport.arrayOf;
import static com.platform.saga.orchestrator.ai.provider.JsonSchemaSupport.number;
import static com.platform.saga.orchestrator.ai.provider.JsonSchemaSupport.object;
import static com.platform.saga.orchestrator.ai.provider.JsonSchemaSupport.properties;
import static com.platform.saga.orchestrator.ai.provider.JsonSchemaSupport.string;
import static com.platform.saga.orchestrator.ai.provider.JsonSchemaSupport.stringEnum;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Advisory output for a human. The schema allows every {@link EvidenceField}; narrowing {@code
 * evidenceUsed} to what a given route was actually shown is a Java validation, so all four stages
 * share this one schema.
 */
public record SpecializedAnalysisOutput(
    String summary,
    List<EvidenceField> evidenceUsed,
    List<String> hypotheses,
    List<String> unverifiableAspects,
    List<String> manualChecks,
    double confidence) {

  public static final Map<String, Object> JSON_SCHEMA =
      object(
          properties(
              "summary", string(),
              "evidenceUsed", arrayOf(stringEnum(enumNames(EvidenceField.values()))),
              "hypotheses", arrayOf(string()),
              "unverifiableAspects", arrayOf(string()),
              "manualChecks", arrayOf(string()),
              "confidence", number()),
          List.of(
              "summary",
              "evidenceUsed",
              "hypotheses",
              "unverifiableAspects",
              "manualChecks",
              "confidence"));

  private static List<String> enumNames(Enum<?>[] values) {
    return Arrays.stream(values).map(Enum::name).toList();
  }
}
