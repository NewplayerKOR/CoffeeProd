package com.back.coffeeprod.domain.recommendation.ai;

import com.back.coffeeprod.domain.product.repository.AiAvailableProductRow;
import com.back.coffeeprod.domain.product.repository.ProductRepository;
import com.back.coffeeprod.domain.member.entity.MemberStatus;
import com.back.coffeeprod.domain.member.repository.MemberRepository;
import com.back.coffeeprod.global.exception.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AiCatalog {
    private final ProductRepository products;
    private final MemberRepository members;
    public record Candidate(long productId, int price, String roast, boolean decaf, short acidity, short body, short sweetness, short aroma) {}
    public record Selection(long productId,List<String> attributes) {}
    public record Recommendation(long productId,String name,int price,int stockQuantity,int weightGrams,String href,List<String> reasons) {}
    public void requireActive(long memberId) {
        var member=members.findById(memberId).orElseThrow(()->new CustomException(ErrorCode.AUTHENTICATION_REQUIRED));
        if(member.getStatus()!=MemberStatus.ACTIVE)throw new CustomException(ErrorCode.ACCESS_DENIED);
    }
    private static final int CANDIDATE_LIMIT = 20;
    private static final int PREFERRED_DECAF_TARGET = 10;

    @Transactional(readOnly=true)
    public List<Candidate> candidates(long memberId, AiDecafRequirement.Mode decafMode) {
        requireActive(memberId);
        List<com.back.coffeeprod.domain.product.entity.Product> selected = switch (decafMode) {
            case REQUIRED -> products.findAiCandidates(Boolean.TRUE, PageRequest.of(0, CANDIDATE_LIMIT));
            case EXCLUDED -> products.findAiCandidates(Boolean.FALSE, PageRequest.of(0, CANDIDATE_LIMIT));
            case PREFERRED -> mergePreferredCandidates();
            case NONE -> products.findAiCandidates(null, PageRequest.of(0, CANDIDATE_LIMIT));
        };
        return selected.stream().map(p -> {
            var c = p.getCoffeeProfile();
            return new Candidate(p.getId(), p.getPrice(), p.getRoastLevel().name(), c.isDecaf(), c.getAcidity(), c.getBody(), c.getSweetness(), c.getAroma());
        }).toList();
    }

    // 선호·선택 요청은 최대 20개 안에서 디카페인과 일반 원두를 균형 있게 함께 전달한다.
    private List<com.back.coffeeprod.domain.product.entity.Product> mergePreferredCandidates() {
        var decaf = products.findAiCandidates(Boolean.TRUE, PageRequest.of(0, CANDIDATE_LIMIT));
        var regular = products.findAiCandidates(Boolean.FALSE, PageRequest.of(0, CANDIDATE_LIMIT));
        int decafTake = Math.min(decaf.size(), Math.max(PREFERRED_DECAF_TARGET, CANDIDATE_LIMIT - regular.size()));
        int regularTake = Math.min(regular.size(), CANDIDATE_LIMIT - decafTake);
        var merged = new ArrayList<com.back.coffeeprod.domain.product.entity.Product>(decafTake + regularTake);
        merged.addAll(decaf.subList(0, decafTake));
        merged.addAll(regular.subList(0, regularTake));
        return merged;
    }

    // 외부 호출을 DB 트랜잭션 밖에서 수행하고 결과 작성 직전에 새 트랜잭션으로 다시 읽는다.
    @Transactional(readOnly=true)
    public List<Recommendation> resolve(long memberId, List<Selection> selections, Set<Long> allowed, AiDecafRequirement.Mode decafMode) {
        requireActive(memberId);
        Boolean decafFilter = switch (decafMode) {
            case REQUIRED -> Boolean.TRUE;
            case EXCLUDED -> Boolean.FALSE;
            case PREFERRED, NONE -> null;
        };
        var fresh = products.findAiAvailable(selections.stream().map(Selection::productId).toList(), decafFilter);
        var byId = new HashMap<Long, AiAvailableProductRow>();
        fresh.forEach(product -> byId.put(product.productId(), product));
        var results = new ArrayList<Recommendation>();
        for (var selection : selections) {
            var product = byId.get(selection.productId());
            if (product == null || !allowed.contains(product.productId())) {
                continue;
            }
            var facts = Map.of(
                    "ROAST", "로스팅: " + product.roastLevel().name(),
                    "DECAF", product.decaf() ? "디카페인 원두" : "카페인 함유 원두",
                    "ACIDITY", "산미 " + product.acidity() + "/5",
                    "BODY", "바디 " + product.body() + "/5",
                    "SWEETNESS", "단맛 " + product.sweetness() + "/5",
                    "AROMA", "향 " + product.aroma() + "/5",
                    "PRICE", "판매 가격 " + product.price() + "원"
            );
            var reasons = selection.attributes().stream().map(facts::get).toList();
            results.add(new Recommendation(
                    product.productId(), product.name(), product.price(), product.stockQuantity(),
                    product.weightGrams(), "/products/" + product.productId(), reasons
            ));
        }
        return results;
    }
}
