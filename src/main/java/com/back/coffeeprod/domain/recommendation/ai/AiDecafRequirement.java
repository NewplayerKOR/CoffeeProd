package com.back.coffeeprod.domain.recommendation.ai;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class AiDecafRequirement {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final String KOREAN_DECAF = "디카페인(?:\\s*(?:원두|커피|상품))?";
    private static final String ENGLISH_DECAF = "decaf(?:feinated)?(?:\\s+(?:beans?|coffee))?";
    private static final Pattern REQUIRED = Pattern.compile(
            KOREAN_DECAF + "\\s*(?:으로\\s*)?만(?!족|큼|들)"
                    + "|(?:반드시|무조건|꼭)\\s*" + KOREAN_DECAF
                    + "|" + KOREAN_DECAF + "\\s*(?:이|은|가)?\\s*필수"
                    + "|\\b(?:only\\s+" + ENGLISH_DECAF + "|" + ENGLISH_DECAF + "\\s+only)\\b"
    );
    private static final Pattern OPTIONAL_OR_EXCLUDED = Pattern.compile(
            KOREAN_DECAF + "\\s*(?:만\\s*)?(?:은|는|이|을)?\\s*(?:제외|빼|아니|아닌|말고|피하|필요\\s*없)"
                    + "|" + KOREAN_DECAF + "\\s*(?:이|은|가)?\\s*필수\\s*(?:는|가)?\\s*아니"
                    + "|" + KOREAN_DECAF + "\\s*(?:으로\\s*)?만\\s*(?:추천|선택|고르|골라)[^.!?\\n]{0,12}"
                    + "(?:필요\\s*없|지\\s*(?:말|마세요))"
                    + "|(?:일반|카페인\\s*함유)\\s*(?:원두|커피|상품)?\\s*(?:도|여도|이어도)\\s*(?:괜찮|가능|좋|돼|됩니다)"
                    + "|\\b" + ENGLISH_DECAF + "\\s+only\\s+if\\b"
                    + "|\\b(?:not\\s+(?:just\\s+|only\\s+)?" + ENGLISH_DECAF
                    + "|no\\s+" + ENGLISH_DECAF
                    + "|" + ENGLISH_DECAF + "\\s+(?:is\\s+)?(?:optional|not\\s+required))\\b"
    );

    private AiDecafRequirement() {
    }

    static boolean matches(String preference) {
        var normalized = Normalizer.normalize(preference, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        normalized = WHITESPACE.matcher(normalized).replaceAll(" ");
        return REQUIRED.matcher(normalized).find() && !OPTIONAL_OR_EXCLUDED.matcher(normalized).find();
    }
}
