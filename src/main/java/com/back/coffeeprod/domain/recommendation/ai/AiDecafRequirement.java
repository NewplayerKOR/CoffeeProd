package com.back.coffeeprod.domain.recommendation.ai;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class AiDecafRequirement {
    enum Mode {
        REQUIRED,
        PREFERRED,
        EXCLUDED,
        NONE
    }

    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final String KO_DECAF_NOUN = "(?:디\\s*카페인|무\\s*카페인|노\\s*카페인|논\\s*카페인|카페인\\s*(?:프리|제거))";
    private static final String KO_DECAF = KO_DECAF_NOUN + "(?:\\s*(?:원두|커피|상품|블렌드))?";
    private static final String EN_DECAF_NOUN = "(?:decaf(?:feinated)?|caffeine[\\s-]*free)";
    private static final String EN_DECAF = EN_DECAF_NOUN + "(?:\\s+(?:beans?|coffee|roast|blend))?";

    // 비교·비요청 문맥은 의도 판별 전에 제거한다.
    private static final Pattern NON_REQUEST_MENTION = Pattern.compile(
            KO_DECAF + "\\s*(?:만큼|처럼|같이|보다|만들(?:기|어|고|면)?)"
                    + "|\\b(?:as\\s+[a-z]+\\s+as|like)\\s+" + EN_DECAF + "\\b"
    );

    // 디카페인 배타 조건을 완화하거나 일반 원두 병행을 허용하는 표현을 우선 판별한다.
    private static final Pattern RELAXED_EXCLUSIVITY = Pattern.compile(
            KO_DECAF + "\\s*(?:으로\\s*)?만\\s*(?:추천|선택|고르|골라)[^.!?\\n]{0,16}(?:필요\\s*없|지\\s*(?:말|마세요|마))"
                    + "|" + KO_DECAF + "\\s*(?:이|은|가)?\\s*필수\\s*(?:는|가)?\\s*아니"
                    + "|" + KO_DECAF + "\\s*(?:이|가)?\\s*아니(?:어도|더라도)"
                    + "|(?:일반|카페인\\s*함유)\\s*(?:원두|커피|상품)?\\s*(?:도|여도|이어도)\\s*(?:괜찮|가능|좋|돼|됩니다)"
                    + "|\\b" + EN_DECAF + "\\s+only\\s+if\\b"
                    + "|\\b(?:not\\s+(?:just|only)\\s+" + EN_DECAF
                    + "|not\\s+" + EN_DECAF + "\\s+only"
                    + "|" + EN_DECAF + "\\s+(?:is\\s+)?(?:optional|not\\s+required))\\b"
    );

    // 디카페인을 명시적으로 제외하는 표현을 판별한다.
    private static final Pattern EXCLUDED = Pattern.compile(
            KO_DECAF + "\\s*(?:만\\s*)?(?:은|는|이|가|을|를)?\\s*(?:제외|빼|뺀|말고|피하|피해|싫|안\\s*원|원하지\\s*않|필요\\s*없|아닌|아니면)"
                    + "|" + KO_DECAF + "\\s*(?:은|는|을|를)?\\s*추천\\s*하지\\s*(?:말|마)"
                    + "|카페인(?:이|을)?\\s*(?:있는|함유된)\\s*(?:원두|커피|상품)"
                    + "|\\b(?:no|without|exclude|excluding|avoid)\\s+" + EN_DECAF + "\\b"
                    + "|\\bnon[\\s-]*" + EN_DECAF + "\\b"
                    + "|\\bnot\\s+" + EN_DECAF + "(?!\\s+only\\b)\\b"
    );

    // 디카페인을 선호하지만 필수로 강제하지 않는 표현을 판별한다.
    private static final Pattern SOFT_PREFERRED = Pattern.compile(
            KO_DECAF + "\\s*(?:이라면|이면|라면|도)\\s*(?:좋|괜찮|가능|추천|부탁)"
                    + "|(?:가능하면|있으면|가급적|되도록)\\s*" + KO_DECAF
                    + "|\\b" + EN_DECAF + "\\s+if\\s+possible\\b"
                    + "|\\bprefer(?:ably)?\\s+" + EN_DECAF + "\\b"
    );

    // 디카페인·무카페인을 직접 요청하는 표현을 판별한다.
    private static final Pattern DIRECT_DECAF = Pattern.compile(
            KO_DECAF_NOUN
                    + "|카페인(?:이|을|은|도)?\\s*(?:없(?:는|이|고|어|으)|안\\s*들(?:어|었)|제외|뺀|빼고|피하|피해|못\\s*마시|안\\s*되|금지)"
                    + "|\\b" + EN_DECAF_NOUN + "\\b"
                    + "|\\b(?:no|without|zero)\\s+caffeine\\b"
    );

    // 야간 음용·카페인 민감 등 디카페인 후보를 함께 제시해야 하는 간접 표현을 판별한다.
    private static final Pattern IMPLICIT_PREFERRED = Pattern.compile(
            "(?:밤에|늦은\\s*밤|밤\\s*늦게|저녁에|야간|늦은\\s*시간|취침|잠\\s*(?:안|못|들)|(?:잠)?자기\\s*전|임산부|임신|수유)"
                    + "|카페인(?:이|을|은|도)?\\s*(?:적(?:은|게)|부담|민감|약해|줄이)"
                    + "|\\b(?:late\\s+night|before\\s+bed|bedtime|pregnant|caffeine\\s+sensitive|low[\\s-]?caffeine)\\b"
    );

    private AiDecafRequirement() {
    }

    static Mode classify(String preference) {
        var normalized = Normalizer.normalize(preference, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        normalized = WHITESPACE.matcher(normalized).replaceAll(" ");
        var cleaned = NON_REQUEST_MENTION.matcher(normalized).replaceAll(" ");
        cleaned = WHITESPACE.matcher(cleaned).replaceAll(" ");

        if (RELAXED_EXCLUSIVITY.matcher(cleaned).find()) {
            return Mode.PREFERRED;
        }
        if (EXCLUDED.matcher(cleaned).find()) {
            return Mode.EXCLUDED;
        }
        if (SOFT_PREFERRED.matcher(cleaned).find()) {
            return Mode.PREFERRED;
        }
        if (DIRECT_DECAF.matcher(cleaned).find()) {
            return Mode.REQUIRED;
        }
        if (IMPLICIT_PREFERRED.matcher(cleaned).find()) {
            return Mode.PREFERRED;
        }
        return Mode.NONE;
    }

    static boolean matches(String preference) {
        return classify(preference) == Mode.REQUIRED;
    }
}
