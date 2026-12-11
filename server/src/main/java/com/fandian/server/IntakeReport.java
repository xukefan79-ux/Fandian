package com.fandian.server;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/intake")
class IntakeReport {
    private final FoodDiary diary;
    private final Meals meals;
    IntakeReport(FoodDiary diary, Meals meals) { this.diary = diary; this.meals = meals; }

    record Known(BigDecimal total, int missing) {}
    record Intake(BigDecimal kcal, BigDecimal protein, BigDecimal carbs, BigDecimal fat,
                  BigDecimal fiber, BigDecimal sodiumMg, BigDecimal priceCents) {}
    record Summary(LocalDate end, int days, int menuRecords, int directRecords, Known kcal, Known protein,
                   Known carbs, Known fat, Known fiber, Known sodiumMg, Known priceCents) {}

    @GetMapping
    @Transactional(readOnly=true)
    Summary report(@RequestAttribute("uid") long user,@RequestParam(defaultValue="7") int days) {
        Http.require(days==1 || days==7 || days==30,"支持当日、近 7 天或近 30 天");
        LocalDate end=LocalDate.now(Meals.ZONE);
        var direct=diary.history(user,days,end,true);
        var menu=meals.historyForPeriod(user,end.minusDays(days-1L),end.plusDays(1));
        List<Intake> rows=new ArrayList<>();
        for(var entry:direct) {
            var f=entry.food();
            rows.add(new Intake(f.kcal(),f.protein(),f.carbs(),f.fat(),f.fiber(),f.sodiumMg(),
                f.priceCents()==null?null:BigDecimal.valueOf(f.priceCents())));
        }
        for(var entry:menu) {
            rows.add(new Intake(BigDecimal.valueOf(entry.kcal()),number(entry.protein()),number(entry.carbs()),
                number(entry.fat()),number(entry.fiber()),null,BigDecimal.valueOf(entry.totalCents())));
        }
        return new Summary(end,days,menu.size(),direct.size(),sum(rows,Intake::kcal),sum(rows,Intake::protein),
            sum(rows,Intake::carbs),sum(rows,Intake::fat),sum(rows,Intake::fiber),sum(rows,Intake::sodiumMg),
            sum(rows,Intake::priceCents));
    }

    private static BigDecimal number(Double value) { return value==null?null:BigDecimal.valueOf(value); }
    private static Known sum(List<Intake> rows,Function<Intake,BigDecimal> field) {
        BigDecimal total=BigDecimal.ZERO;
        int missing=0;
        for (var row:rows) {
            var value=field.apply(row);
            if(value==null) missing++; else total=total.add(value);
        }
        return new Known(total,missing);
    }
}
