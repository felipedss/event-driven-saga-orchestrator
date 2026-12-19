package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import java.util.Set;

class PaymentAnalysisStageTest extends SpecializedAnalysisStageTestBase {

  @Override
  protected PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> stage() {
    return new PaymentAnalysisStage(aiModelClient);
  }

  @Override
  protected StageName expectedStageName() {
    return StageName.PAYMENT_ANALYSIS;
  }

  @Override
  protected Set<EvidenceField> providedEvidence() {
    return PaymentAnalysisStage.PROVIDED_EVIDENCE;
  }
}
