package com.back.coffeeprod.domain.recommendation.ai;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiDecafRequirementTest {
    @ParameterizedTest
    @ValueSource(strings = {
            "카페인을 피하고 있어 디카페인 원두만 추천해 주세요. 산미가 낮으면 좋겠습니다.",
            "산미가 적고 디카페인을 추천해줘",
            "디카페인 추천해줘",
            "디카페인 커피 찾아주세요",
            "디카페인 원두로 골라줘",
            "디카페인만 추천", "디카페인 커피로 골라 주세요. 디카페인으로만 부탁해요.",
            "반드시 디카페인", "디카페인이 필수",
            "카페인 없는 고소한 커피 추천해줘", "무카페인 원두", "노카페인 커피", "카페인 프리 원두",
            "DECAF   ONLY", "only decaf beans", "decaffeinated coffee only",
            "low acidity decaf coffee", "caffeine-free beans", "coffee without caffeine"
    })
    void recognizesDirectAndExplicitDecafRequirements(String preference) {
        assertEquals(AiDecafRequirement.Mode.REQUIRED, AiDecafRequirement.classify(preference));
        assertTrue(AiDecafRequirement.matches(preference));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "디카페인이면 좋아요",
            "디카페인 원두라면 좋겠어요",
            "디카페인도 추천해줘",
            "가능하면 디카페인으로 추천해 주세요",
            "디카페인 아니어도",
            "디카페인만 고르지 마세요. 일반 원두도 괜찮아",
            "디카페인이 필수는 아니에요",
            "디카페인만 추천할 필요 없어요",
            "디카페인만 추천하지 마세요",
            "디카페인만 추천하지 말아 주세요",
            "not decaf only",
            "not only decaf coffee",
            "decaf only if possible",
            "decaf is optional",
            "prefer decaf coffee",
            "밤에 마실 산미 적은 커피 추천해줘",
            "임산부가 마실 부드러운 원두",
            "카페인 부담 적은 커피"
    })
    void classifiesOptionalAndPreferredDecafRequests(String preference) {
        assertEquals(AiDecafRequirement.Mode.PREFERRED, AiDecafRequirement.classify(preference));
        assertFalse(AiDecafRequirement.matches(preference));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "디카페인은 제외",
            "디카페인 빼고 추천해줘",
            "디카페인 말고 일반 커피",
            "디카페인 아닌 원두",
            "디카페인 커피가 아닌 걸로",
            "디카페인만 빼고 추천해줘",
            "디카페인 추천하지 마세요",
            "가능하면 디카페인 아닌 걸로",
            "카페인 있는 커피 추천해줘",
            "no decaf",
            "without decaf",
            "exclude decaf beans",
            "non-decaf coffee",
            "not decaf coffee"
    })
    void classifiesExplicitDecafExclusions(String preference) {
        assertEquals(AiDecafRequirement.Mode.EXCLUDED, AiDecafRequirement.classify(preference));
        assertFalse(AiDecafRequirement.matches(preference));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "산미가 적고 묵직한 커피",
            "군밤 향이 나는 고소한 커피",
            "디카페인 만들기",
            "디카페인 원두만큼 향이 부드러운 커피",
            "smooth coffee like decaf"
    })
    void preservesGeneralModeForUnrelatedRequests(String preference) {
        assertEquals(AiDecafRequirement.Mode.NONE, AiDecafRequirement.classify(preference));
        assertFalse(AiDecafRequirement.matches(preference));
    }
}
