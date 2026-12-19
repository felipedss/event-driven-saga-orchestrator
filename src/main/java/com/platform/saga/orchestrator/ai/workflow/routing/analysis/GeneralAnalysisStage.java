package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.provider.AiModelClient;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageResult;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Fallback route (ADR-0019 R6): neutral summary when no specialized route applies. */
@Component
@RequiredArgsConstructor
public class GeneralAnalysisStage
    implements PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> {

  static final Set<EvidenceField> PROVIDED_EVIDENCE = EnumSet.allOf(EvidenceField.class);

  private static final String SYSTEM_PROMPT =
      """
      General Analysis. You are giving a human operator a neutral diagnostic summary of a
      distributed order saga for which no specialized analysis applies. Explain why no specialized
      route applied, using the routing rule and routing notes you are given.

      You must not claim any domain-specific root cause that the evidence does not support.
      """
          + SpecializedAnalysisSupport.COMMON_RULES;

  private final AiModelClient aiModelClient;

  @Override
  public StageResult<SpecializedAnalysisOutput> execute(
      SpecializedAnalysisInput input, UUID analysisId) {
    return SpecializedAnalysisSupport.run(
        aiModelClient,
        StageName.GENERAL_ANALYSIS,
        SYSTEM_PROMPT,
        PROVIDED_EVIDENCE,
        input,
        analysisId);
  }
}
