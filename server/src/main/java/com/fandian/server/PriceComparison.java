package com.fandian.server;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/prices")
class PriceComparison {
    record Offer(String platform, String fulfillment, String spec, String source, Long observedAt,
                 Long validUntil, Integer itemCents, Integer packingCents, Integer deliveryCents,
                 Integer minimumCents, Integer confirmedDiscountCents, Integer etaMinutes) {}
    record Request(String spec, List<Offer> offers) {}
    record Option(Offer offer, int totalCents, boolean eligible, List<String> issues) {}
    record Result(long comparedAt, List<Option> options, List<Option> cheapest,
                  List<Option> fastest, List<Option> pickup) {}

    @PostMapping("/compare")
    Result compare(@RequestBody Request input) {
        String spec=Http.text(input.spec(),80,true,"对比规格");
        Http.require(input.offers()!=null && !input.offers().isEmpty() && input.offers().size()<=20,
            "请提供 1 至 20 个同一店铺、同一菜品的报价");
        long now=Instant.now().toEpochMilli();
        List<Option> options=new ArrayList<>();
        Set<List<String>> seen=new HashSet<>();
        for(Offer offer:input.offers()) {
            Http.require(offer!=null,"报价为空");
            String platform=Http.text(offer.platform(),40,true,"平台");
            String way=Http.option(offer.fulfillment(),Set.of("DELIVERY","PICKUP"),"取餐方式");
            String offerSpec=Http.text(offer.spec(),80,true,"报价规格");
            Http.require(seen.add(List.of(platform,way,offerSpec)),"同平台、方式和规格请仅提供一条报价");
            Http.option(offer.source(),Set.of("MENU","RECEIPT","MANUAL"),"价格来源");
            Http.require(offer.observedAt()!=null && offer.observedAt()>0 && offer.observedAt()<=now,
                "请填写实际看到价格的时间");
            Http.require(offer.validUntil()==null || offer.validUntil()>=offer.observedAt(),"有效期早于观察时间");
            int item=fee(offer.itemCents()),packing=fee(offer.packingCents()),delivery=fee(offer.deliveryCents());
            int minimum=fee(offer.minimumCents()),discount=fee(offer.confirmedDiscountCents());
            Http.require(!way.equals("PICKUP") || delivery==0,"自取的配送费应为零");
            Http.require(discount<=item+packing+delivery,"已确认优惠超过总价");
            Http.whole(offer.etaMinutes(),0,1440,false,"预计取餐或送达分钟数");
            List<String> issues=new ArrayList<>();
            if(!spec.equals(offerSpec)) issues.add("规格不同");
            if(item<minimum) issues.add("未达起订金额");
            if(offer.validUntil()==null) issues.add("有效期未确认");
            else if(offer.validUntil()<now) issues.add("报价已过期");
            options.add(new Option(offer,item+packing+delivery-discount,issues.isEmpty(),issues));
        }
        List<Option> eligible=options.stream().filter(Option::eligible)
            .sorted(Comparator.comparingInt(Option::totalCents)).toList();
        var timed=eligible.stream().filter(o->o.offer().etaMinutes()!=null).toList();
        int fastest=timed.stream().mapToInt(o->o.offer().etaMinutes()).min().orElse(-1);
        return new Result(now,options,eligible.stream().filter(o->o.totalCents()==eligible.getFirst().totalCents()).toList(),
            timed.stream().filter(o->o.offer().etaMinutes()==fastest).toList(),
            eligible.stream().filter(o->o.offer().fulfillment().equals("PICKUP")).toList());
    }
    private static int fee(Integer cents) { return Http.whole(cents,0,99900,true,"金额（分）"); }
}
