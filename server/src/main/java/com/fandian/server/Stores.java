package com.fandian.server;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/stores")
class StoreApi {
    private final Stores stores;
    StoreApi(Stores stores) { this.stores = stores; }

    @GetMapping
    List<Stores.Store> list(@RequestAttribute("uid") long user) { return stores.list(user); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Stores.Store create(@RequestAttribute("uid") long user, @RequestBody Stores.Form form) { return stores.add(user, form); }
    @PutMapping("/{id}")
    Stores.Store change(@RequestAttribute("uid") long user, @PathVariable long id, @RequestBody Stores.Form form) {
        return stores.update(user, id, form);
    }
    @PostMapping("/{id}/dishes") @ResponseStatus(HttpStatus.CREATED)
    Stores.Store dish(@RequestAttribute("uid") long user, @PathVariable long id, @RequestBody Stores.DishForm form) {
        return stores.addDish(user, id, form);
    }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@RequestAttribute("uid") long user, @PathVariable long id) { stores.delete(user, id); }
}

@Service
class Stores {
    static final Set<String> MODES = Set.of("DINE_IN", "DELIVERY");
    static final Set<String> SOURCES = Set.of("OFFLINE", "DELIVERY");
    static final Set<String> KINDS = Set.of("RICE","NOODLES","DUMPLINGS","SET","SIDE","SOUP","STAPLE");
    private final JdbcTemplate db;
    Stores(JdbcTemplate db) { this.db = db; }

    record Form(String name, String mode, String source, String address, Integer walkMinutes,
        Integer deliveryMinutes, Integer deliveryCents, Integer minimumCents, Integer budgetMinCents,
        Integer budgetMaxCents, String tags, String exclusions, Boolean open, String platform, List<DishForm> dishes) {}
    record DishForm(String name, String kind, Integer priceCents, Integer standardGrams, Double kcal,
        Double protein, Double carbs, Double fat, Double fiber, String ingredients, String tags, Boolean available) {}
    record MenuSource(String spec, String origin, String observedOn) {}
    record Dish(long id, long storeId, String name, String kind, int priceCents, Integer standardGrams,
        Double kcal, Double protein, Double carbs, Double fat, Double fiber, String ingredients, String tags, boolean available, MenuSource menuSource) {}
    record Store(long id, String name, String mode, String source, String address, Integer walkMinutes,
        Integer deliveryMinutes, Integer deliveryCents, Integer minimumCents, Integer budgetMinCents,
        Integer budgetMaxCents, String tags, String exclusions, boolean open, String platform,
        Double rating, Integer monthlySales, long updatedAt, List<Dish> dishes) {}

    List<Store> list(long user) {
        var all = db.queryForList("SELECT id FROM stores WHERE owner_id=? AND deleted_at IS NULL ORDER BY id", Long.class, user);
        return all.stream().map(id -> find(user, id)).toList();
    }

    Store find(long user, long id) {
        var refs = db.query("SELECT * FROM stores WHERE id=? AND owner_id=? AND deleted_at IS NULL", (result,row) ->
            new Store(result.getLong("id"), result.getString("name"), result.getString("mode"), result.getString("source"),
                result.getString("address"), result.getObject("walk_minutes", Integer.class),
                result.getObject("delivery_minutes", Integer.class), result.getObject("delivery_cents", Integer.class),
                result.getObject("minimum_cents", Integer.class), result.getObject("budget_min_cents", Integer.class),
                result.getObject("budget_max_cents", Integer.class), result.getString("tags"), result.getString("exclusions"),
                result.getBoolean("is_open"), result.getString("platform"), result.getObject("rating", Double.class),
                result.getObject("monthly_sales", Integer.class), result.getTimestamp("updated_at").getTime(), List.of()),
            id, user);
        if (refs.isEmpty()) throw Http.missing();
        Store s = refs.getFirst();
        var dishes = db.query("SELECT d.*, m.spec, m.origin, m.observed_on FROM dishes d LEFT JOIN dish_menu_sources m ON m.dish_id=d.id WHERE d.store_id=? ORDER BY d.id",
            (d, row) -> new Dish(d.getLong("id"), d.getLong("store_id"), d.getString("name"), d.getString("kind"),
                d.getInt("price_cents"), d.getObject("standard_grams", Integer.class), d.getObject("kcal", Double.class),
                d.getObject("protein", Double.class), d.getObject("carbs", Double.class), d.getObject("fat", Double.class),
                d.getObject("fiber", Double.class), d.getString("ingredients"), d.getString("tags"), d.getBoolean("available"),
                d.getString("spec")==null ? null : new MenuSource(d.getString("spec"),d.getString("origin"),d.getString("observed_on"))), id);
        return new Store(s.id(),s.name(),s.mode(),s.source(),s.address(),s.walkMinutes(),s.deliveryMinutes(),
            s.deliveryCents(),s.minimumCents(),s.budgetMinCents(),s.budgetMaxCents(),s.tags(),s.exclusions(),
            s.open(),s.platform(),s.rating(),s.monthlySales(),s.updatedAt(),dishes);
    }

    @Transactional
    public Store add(long owner, Form in) {
        validate(in);
        var initialDishes = in.dishes() == null ? List.<DishForm>of() : in.dishes();
        Http.require(initialDishes.size() <= 50, "一次最多提交 50 道菜");
        long id = insert("""
            INSERT INTO stores(name,mode,source,address,walk_minutes,delivery_minutes,delivery_cents,minimum_cents,
                budget_min_cents,budget_max_cents,tags,exclusions,is_open,platform,updated_at,owner_id)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """, values(in, owner));
        for (DishForm dish : initialDishes) insertDish(id, dish);
        return find(owner, id);
    }

    @Transactional
    public Store update(long owner, long id, Form in) {
        validate(in);
        // Keep the join keys in existing histories meaningful.
        lockForEdit(owner,id);
        var old = find(owner, id);
        Http.require(old.mode().equals(in.mode()) && old.source().equals(in.source()), "请为另一种就餐方式添加单独的店铺");
        var data = java.util.Arrays.copyOf(values(in, id), 17);
        data[16] = owner;
        db.update("""
            UPDATE stores SET name=?, mode=?, source=?, address=?, walk_minutes=?, delivery_minutes=?, delivery_cents=?,
              minimum_cents=?, budget_min_cents=?, budget_max_cents=?, tags=?, exclusions=?, is_open=?, platform=?, updated_at=GREATEST(?,TIMESTAMPADD(MICROSECOND,1000,updated_at))
            WHERE id=? AND owner_id=? AND deleted_at IS NULL
            """, data);
        return find(owner, id);
    }

    @Transactional
    public Store addDish(long user, long id, DishForm in) {
        lockForEdit(user,id);
        insertDish(id, in);
        db.update("UPDATE stores SET updated_at=GREATEST(UTC_TIMESTAMP(3),TIMESTAMPADD(MICROSECOND,1000,updated_at)) WHERE id=?",id);
        return find(user, id);
    }

    private void lockForEdit(long user,long id) {
        if(db.queryForList("SELECT id FROM stores WHERE id=? AND owner_id=? AND deleted_at IS NULL FOR UPDATE",Long.class,id,user).isEmpty())
            throw Http.missing();
    }

    void delete(long owner, long id) {
        if (db.update("UPDATE stores SET deleted_at=? WHERE id=? AND owner_id=? AND deleted_at IS NULL",
            Timestamp.from(Instant.now()),id,owner) == 0) throw Http.missing();
    }

    private static Object[] values(Form in, long last) {
        return new Object[]{in.name().strip(),in.mode(),in.source(),in.address().strip(),in.walkMinutes(),
            in.deliveryMinutes(),in.deliveryCents(),in.minimumCents(),in.budgetMinCents(),in.budgetMaxCents(),
            Http.text(in.tags(),300,false,"口味"),Http.text(in.exclusions(),300,false,"忌口备注"),
            in.open() == null || in.open(), Http.text(in.platform(),40,false,"平台"),Timestamp.from(Instant.now()),last};
    }

    private static void validate(Form in) {
        boolean delivery = Http.option(in.mode(), MODES,"就餐方式").equals("DELIVERY");
        Http.option(in.source(), SOURCES,"店铺来源");
        Http.text(in.name(),80,true,"店名");
        Http.text(in.address(),200,true,"地址");
        Http.whole(in.walkMinutes(),0,180,!delivery,"步行时间");
        Http.whole(in.deliveryMinutes(),1,240,delivery,"送达时间");
        Http.whole(in.deliveryCents(),0,99900,delivery,"配送费");
        Http.whole(in.minimumCents(),0,99900,delivery,"起送价");
        Http.whole(in.budgetMinCents(),0,99900,false,"最低预算");
        Http.whole(in.budgetMaxCents(),0,99900,false,"最高预算");
        Http.require(in.budgetMinCents() == null || in.budgetMaxCents() == null || in.budgetMaxCents() >= in.budgetMinCents(),
            "最高预算不能低于最低预算");
    }

    long insertDish(long store, DishForm d) {
        Http.text(d.name(),80,true,"菜品名称");
        Http.option(d.kind(),KINDS,"餐品类别");
        Http.whole(d.priceCents(),0,99900,true,"菜价");
        Http.whole(d.standardGrams(),1,3000,false,"标准份克重");
        Http.decimal(d.kcal(),0,9000,false,"标准份热量");
        Http.require(d.kcal() == null || d.standardGrams() != null, "录入标准份热量时请填写标准份克重");
        for (Double n : new Double[]{d.protein(),d.carbs(),d.fat(),d.fiber()}) Http.decimal(n,0,1000,false,"营养成分");
        Http.require(d.standardGrams() != null || d.protein() == null && d.carbs() == null &&
            d.fat() == null && d.fiber() == null, "录入营养数据时请填写标准份克重");
        return insert("""
            INSERT INTO dishes(store_id,name,kind,price_cents,standard_grams,kcal,protein,carbs,fat,fiber,ingredients,tags,available)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)
            """, store,d.name().strip(),d.kind(),d.priceCents(),d.standardGrams(),d.kcal(),d.protein(),d.carbs(),d.fat(),
            d.fiber(),Http.text(d.ingredients(),300,false,"配料"),Http.text(d.tags(),300,false,"口味"),
            d.available()==null || d.available());
    }

    private long insert(String sql, Object... parameters) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i=0; i<parameters.length; i++) statement.setObject(i+1,parameters[i]);
            return statement;
        },key);
        return java.util.Objects.requireNonNull(key.getKey()).longValue();
    }
}
