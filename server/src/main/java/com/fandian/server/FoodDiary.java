package com.fandian.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/food-diary")
class FoodDiary {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private static final String SELECT = "SELECT entry_id, revision, payload FROM food_diary WHERE user_id=?";
    FoodDiary(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    record Part(String name, Integer amount, String unit, Integer eatenPercent, BigDecimal labelKcal) {
        Part validated() {
            return new Part(Http.text(name,80,true,"食物名称"),Http.whole(amount,1,5000,true,"餐前份量"),
                Http.option(unit,Set.of("g","ml"),"食物单位"),Http.whole(eatenPercent,1,100,true,"食用比例"), Food.quantity(labelKcal,50000));
        }
    }

    record Food(String name, Integer amount, String unit, Long eatenAt, String occasion,
                Integer priceCents, BigDecimal kcal, BigDecimal protein, BigDecimal carbs,
                BigDecimal fat, BigDecimal fiber, BigDecimal sodiumMg, String source, String note, List<Part> parts) {
        Food normalized() {
            Http.require(eatenAt != null && eatenAt >= 0 && eatenAt <= Instant.now().plusSeconds(300).toEpochMilli(),
                "用餐时间应为实际食用的时间");
            boolean mixed = "meal".equals(unit);
            Http.require(mixed ? Integer.valueOf(1).equals(amount) && parts!=null && !parts.isEmpty() && parts.size()<=12
                : parts==null, "整餐请提供 1 至 12 项食物");
            if (mixed) Http.require(parts.stream().allMatch(java.util.Objects::nonNull),"食物项目为空");
            return new Food(Http.text(name, 80, true, "食物名称"), Http.whole(amount,1,5000,true,"实际食用量"),
                Http.option(unit, Set.of("g","ml","meal"), "份量单位"), eatenAt,
                Http.option(occasion, Set.of("早餐","午餐","晚餐","加餐"), "餐次"),
                Http.whole(priceCents,0,99900,false,"实付金额"), quantity(kcal,50000),quantity(protein,5000),
                quantity(carbs,5000),quantity(fat,5000),quantity(fiber,5000),quantity(sodiumMg,500000),
                Http.option(source,Set.of("MANUAL","LABEL","PHOTO_ESTIMATE","ORDER_IMPORT"),"确认来源"),
                Http.text(note,500,false,"补充说明"),mixed ? parts.stream().map(Part::validated).toList() : null);
        }
        private static BigDecimal quantity(BigDecimal value, int max) {
            if (value == null) return null;
            Http.require(value.signum() >= 0 && value.compareTo(BigDecimal.valueOf(max)) <= 0,
                "营养值超出范围");
            BigDecimal normalized = value.stripTrailingZeros();
            Http.require(normalized.scale() <= 3, "营养值最多保留三位小数");
            return normalized;
        }
    }
    record Change(Long baseRevision, Food food) {}
    record Entry(String id, long revision, Food food) {}
    private Entry read(ResultSet row,int index) throws SQLException {
        try {
            return new Entry(row.getString("entry_id"),row.getLong("revision"),
                json.readValue(row.getString("payload"),Food.class).normalized());
        } catch (JsonProcessingException e) { throw new SQLException("Invalid stored food diary",e); }
    }

    @GetMapping("/{id}")
    Entry get(@RequestAttribute("uid") long user,@PathVariable UUID id) {
        return db.query(SELECT+" AND entry_id=?",this::read,user,id.toString()).stream()
            .findFirst().orElseThrow(Http::missing);
    }

    @GetMapping
    List<Entry> history(@RequestAttribute("uid") long user,
                        @RequestParam(defaultValue="7") int days,
                        @RequestParam(required=false) LocalDate end,
                        @RequestParam(defaultValue="false") boolean includeParts) {
        Http.require(days >= 1 && days <= 30,"每次可查 1 至 30 天");
        LocalDate today = LocalDate.now(Meals.ZONE);
        LocalDate last = end == null ? today : end;
        Http.require(!last.isAfter(today) && last.getYear() >= 1970, "日期超出范围");
        return db.query(SELECT+" AND eaten_at_ms>=? AND eaten_at_ms<? ORDER BY eaten_at_ms DESC,entry_id",
            this::read,user,last.minusDays(days-1L).atStartOfDay(Meals.ZONE).toInstant().toEpochMilli(),
            last.plusDays(1).atStartOfDay(Meals.ZONE).toInstant().toEpochMilli())
            .stream().filter(row -> includeParts || row.food().parts()==null).toList();
    }

    @Transactional
    @PutMapping("/{id}")
    Entry save(@RequestAttribute("uid") long user,@PathVariable UUID id,@RequestBody Change change)
        throws JsonProcessingException {
        Http.require(change.baseRevision()!=null && change.baseRevision()>=0 && change.food()!=null,"缺少记录或版本");
        Food food = change.food().normalized();
        String key = id.toString();
        String payload = json.writeValueAsString(food);
        if(change.baseRevision()==0) {
            // The unique key serializes retries arriving from two devices.
            db.update("INSERT INTO food_diary(user_id,entry_id,revision,eaten_at_ms,payload) VALUES(?,?,1,?,?) "+
                "ON DUPLICATE KEY UPDATE revision=revision",user,key,food.eatenAt(),payload);
        }
        Entry current = db.query(SELECT+" AND entry_id=? FOR UPDATE",this::read,user,key).stream()
            .findFirst().orElseThrow(Http::missing);
        long base = change.baseRevision();
        if ((base==current.revision() || base==current.revision()-1) && food.equals(current.food())) return current;
        if (base!=current.revision()) throw new ResponseStatusException(HttpStatus.CONFLICT,
            "记录已在其他设备更新，请重新读取并确认修改");
        db.update("UPDATE food_diary SET revision=revision+1,eaten_at_ms=?,payload=? WHERE user_id=? AND entry_id=?",
            food.eatenAt(),payload,user,key);
        return new Entry(key,current.revision()+1,food);
    }
}
