package com.fandian.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/stores/{storeId}/menu-imports")
class MenuImports {
    record Item(String name,String spec,String kind,Integer priceCents) {}
    record Request(Long expectedUpdatedAt,String origin,LocalDate observedOn,List<Item> items) {}
    private record DishSpec(String name,String spec) {}
    private static final Set<String> ORIGINS=Set.of("ON_SITE","SCREENSHOT","TEXT_MENU","RECEIPT");
    private static final Pattern WEIGHT=Pattern.compile("^([1-9][0-9]{0,3})(克|g)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern VOLUME=Pattern.compile("^([1-9][0-9]{0,3})(毫升|ml)$",Pattern.CASE_INSENSITIVE);
    private final JdbcTemplate db;
    private final Stores stores;
    private final ObjectMapper json;
    MenuImports(JdbcTemplate db, Stores stores, ObjectMapper json) {
        this.db=db;
        this.stores=stores;
        this.json=json;
    }

    @Transactional
    @PutMapping("/{requestId}")
    public Stores.Store confirm(@RequestAttribute("uid") long user, @PathVariable long storeId,
                                @PathVariable UUID requestId, @RequestBody Request input) throws Exception {
        var dates=db.queryForList("SELECT updated_at FROM stores WHERE id=? AND owner_id=? AND deleted_at IS NULL FOR UPDATE",
            java.sql.Timestamp.class,storeId,user);
        if(dates.isEmpty())throw Http.missing();
        Http.option(input.origin(),ORIGINS,"菜单来源");
        Http.require(input.observedOn()!=null && !input.observedOn().isAfter(LocalDate.now(ZoneId.of("Asia/Shanghai"))) &&
            input.observedOn().getYear()>=1970,"请填写实际看到菜单的日期");
        Http.require(input.items()!=null && !input.items().isEmpty() && input.items().size()<=50,"每次请确认 1 至 50 道菜");
        var items=new ArrayList<Item>();
        var seen=new HashSet<DishSpec>();
        for(var row:input.items()) {
            Http.require(row!=null,"菜单项目为空");
            String name=Http.text(row.name(),80,true,"菜名");
            String spec=Http.text(row.spec(),60,true,"规格");
            var weight=WEIGHT.matcher(spec.replace(" ",""));
            var volume=VOLUME.matcher(spec.replace(" ",""));
            if(weight.matches())spec=weight.group(1)+"克";
            else if(volume.matches())spec=volume.group(1)+"毫升";
            Http.require(seen.add(new DishSpec(name,spec)),"同一菜名和规格重复，请合并或移出其中一项");
            items.add(new Item(name,spec,Http.option(row.kind(),Stores.KINDS,"菜品类别"),
                Http.whole(row.priceCents(),0,99900,true,"单价")));
        }
        var request=new Request(input.expectedUpdatedAt(),input.origin(),input.observedOn(),items);
        String payload=json.writeValueAsString(request);
        String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8)));
        var previous=db.queryForList("SELECT digest FROM menu_imports WHERE store_id=? AND request_id=?",String.class,storeId,requestId.toString());
        if(!previous.isEmpty()) {
            if(!previous.getFirst().equals(digest))throw conflict("这次确认已经保存，请重新核对修改的菜单");
            return stores.find(user,storeId);
        }
        if(!Objects.equals(input.expectedUpdatedAt(),dates.getFirst().getTime()))
            throw conflict("店铺菜单已在另一端更新，请查看最新菜单后再确认");
        var menu=stores.find(user,storeId);
        var known=new HashMap<DishSpec,List<Stores.Dish>>();
        for(var dish:menu.dishes()) {
            String spec=dish.menuSource()!=null ? dish.menuSource().spec() :
                dish.standardGrams()!=null ? dish.standardGrams()+"克" : "规格未注明";
            known.computeIfAbsent(new DishSpec(dish.name(),spec),k->new ArrayList<>()).add(dish);
        }
        for(var item:items) {
            var same=known.getOrDefault(new DishSpec(item.name(),item.spec()),List.of());
            Http.require(same.size()<=1,"店内有重名同规格菜品，请先核对规格");
            long dishId;
            if(same.isEmpty()){
                var grams=WEIGHT.matcher(item.spec());
                Integer weight=grams.matches()?Integer.valueOf(grams.group(1)):null;
                dishId=stores.insertDish(storeId,new Stores.DishForm(item.name(),item.kind(),item.priceCents(),
                    weight,null,null,null,null,null,"","",true));
            } else {
                var current=same.getFirst();
                if(current.menuSource()!=null && input.observedOn().isBefore(LocalDate.parse(current.menuSource().observedOn())))
                    throw conflict(item.name()+" 已有更新日期的报价，旧菜单无法覆盖");
                dishId=current.id();
                db.update("UPDATE dishes SET price_cents=?,kind=? WHERE id=?",item.priceCents(),item.kind(),dishId);
            }
            db.update("""
                INSERT INTO dish_menu_sources(dish_id,spec,origin,observed_on) VALUES(?,?,?,?)
                ON DUPLICATE KEY UPDATE origin=?,observed_on=?
                """,dishId,item.spec(),input.origin(),input.observedOn(),input.origin(),input.observedOn());
        }
        db.update("INSERT INTO menu_imports(store_id,request_id,digest,confirmed_menu) VALUES(?,?,?,?)",storeId,requestId.toString(),digest,payload);
        db.update("UPDATE stores SET updated_at=GREATEST(UTC_TIMESTAMP(3),TIMESTAMPADD(MICROSECOND,1000,updated_at)) WHERE id=?",storeId);
        return stores.find(user,storeId);
    }
    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT,message);
    }
}
