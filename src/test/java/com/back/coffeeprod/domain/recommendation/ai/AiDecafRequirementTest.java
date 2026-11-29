package com.back.coffeeprod.domain.recommendation.ai;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiDecafRequirementTest {
    @ParameterizedTest
    @ValueSource(strings = {
            "카페인을 피하고 있어 디카페인 원두만 추천해 주세요. 산미가 낮으면 좋겠습니다.",
            "디카페인만 추천", "디카페인 커피로 골라 주세요. 디카페인으로만 부탁해요.",
            "반드시 디카페인", "디카페인이 필수", "DECAF   ONLY", "only decaf beans", "decaffeinated coffee only"
    })
    void recognizesExplicitDecafRequirements(String preference) {
        assertTrue(AiDecafRequirement.matches(preference));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "산미가 적고 묵직한 커피", "디카페인이면 좋아요", "디카페인 만들기",
            "디카페인은 제외", "디카페인 아니어도", "디카페인만 고르지 마세요. 일반 원두도 괜찮아",
            "디카페인이 필수는 아니에요", "디카페인만 추천할 필요 없어요", "디카페인만 추천하지 마세요", "디카페인만 추천하지 말아 주세요",
            "not decaf only", "not only decaf coffee", "decaf only if possible", "decaf is optional",
            "디카페인 원두만큼 향이 부드러운 커피"
    })
    void preservesGeneralCandidatesForNonMandatoryRequests(String preference) {
        assertFalse(AiDecafRequirement.matches(preference));
    }
}
