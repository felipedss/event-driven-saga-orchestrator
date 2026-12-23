package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import java.util.Set;

class GeneralAnalysisStageTest extends SpecializedAnalysisStageTestBase {

  @Override
  protected PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> stage() {
    return new GeneralAnalysisStage(aiModelClient);
  }

  @Override
  protected StageName expectedStageName() {
    return StageName.GENERAL_ANALYSIS;
  }

  @Override
  protected Set<EvidenceField> providedEvidence() {
    return GeneralAnalysisStage.PROVIDED_EVIDENCE;
  }
}
