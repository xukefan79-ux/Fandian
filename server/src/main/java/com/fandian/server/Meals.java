package com.fandian.server;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/meals")
class MealApi {
    private final Meals meals;
    MealApi(Meals meals) { this.meals = meals; }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Meals.Entry create(@RequestAttribute("uid") long user, @RequestPart("record") Meals.Form form,
                       @RequestPart("photo") MultipartFile photograph) throws IOException {
        return meals.record(user,form,photograph);
    }

    @GetMapping
    List<Meals.Entry> history(@RequestAttribute("uid") long user, @RequestParam(defaultValue="7") int days) {
        return meals.history(user,days);
    }

    @GetMapping("/stats")
    Meals.Stats stats(@RequestAttribute("uid") long user, @RequestParam(defaultValue="7") int days) {
        return meals.stats(user,days);
    }

    @GetMapping("/{id}/photo")
    ResponseEntity<byte[]> photo(@RequestAttribute("uid") long user, @PathVariable long id) {
        var photo=meals.photo(user,id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(photo.type()))
            .header(HttpHeaders.CACHE_CONTROL,"private, no-store").body(photo.data());
    }
}

@Service
class Meals {
    static final ZoneId ZONE=ZoneId.of("Asia/Shanghai");
    private static final Set<String> TIMES=Set.of("BREAKFAST","LUNCH","DINNER");
    private static final Set<String> METHODS=Set.of("REFERENCE_PHOTO","USER_CONFIRMED");
    private static final String ENTRIES="""
        SELECT id,user_id,request_id,eaten_at,meal_type,mode,store_id,store_name,store_source,dish_id,dish_name,
               food_cents,delivery_cents,grams,kcal,protein,carbs,fat,fiber,estimate_method FROM meals
        """;
    private final JdbcTemplate db;
    private final Stores stores;
    private final Profiles profiles;

    Meals(JdbcTemplate db, Stores stores, Profiles profiles) {
        this.db=db; this.stores=stores; this.profiles=profiles;
    }

    record Form(String requestId, Long eatenAt, String mealType, String mode, Long storeId, Long dishId,
        Integer foodCents, Integer deliveryCents, Integer grams, Double kcal, String estimateMethod) {}
    record Entry(long id, long userId, String requestId, long eatenAt, String mealType, String mode, long storeId,
        String storeName, String storeSource, long dishId, String dishName, int foodCents, int deliveryCents,
        int totalCents, int grams, double kcal, Double protein, Double carbs, Double fat, Double fiber,
        String estimateMethod, String photoPath) {}
    record Photo(byte[] data, String type) {}
    record Range(int mealCount, int spendCents, double kcal, double protein, double fiber,
        int unknownProtein, int unknownFiber) {}
    record Stats(int days, String date, String weekStart, int todayRemainingBudgetCents, boolean budgetSet,
        Range today, Range week, Range period, Profiles.Targets targets) {}

    private static final RowMapper<Entry> readEntry=(r,n)->{
        int food=r.getInt("food_cents"), delivery=r.getInt("delivery_cents");
        long id=r.getLong("id");
        return new Entry(id,r.getLong("user_id"),r.getString("request_id"),r.getTimestamp("eaten_at").getTime(),
            r.getString("meal_type"),r.getString("mode"),r.getLong("store_id"),r.getString("store_name"),
            r.getString("store_source"),r.getLong("dish_id"),r.getString("dish_name"),food,delivery,food+delivery,
            r.getInt("grams"),r.getDouble("kcal"),r.getObject("protein",Double.class),r.getObject("carbs",Double.class),
            r.getObject("fat",Double.class),r.getObject("fiber",Double.class),r.getString("estimate_method"),
            "/api/meals/"+id+"/photo");
    };

    List<Entry> history(long user,int days) {
        validateDays(days);
        LocalDate now=LocalDate.now(ZONE);
        return historyForPeriod(user,now.minusDays(days-1L),now.plusDays(1));
    }

    List<Entry> historyForPeriod(long user, LocalDate from, LocalDate until) {
        return db.query(ENTRIES+" WHERE user_id=? AND eaten_at>=? AND eaten_at<? ORDER BY eaten_at DESC,id DESC",
            readEntry,user,atStart(from),atStart(until));
    }

    @Transactional
    public Entry record(long user,Form in,MultipartFile upload) throws IOException {
        String request=Http.text(in.requestId(),36,true,"记录编号");
        try { request=UUID.fromString(request).toString(); }
        catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"记录编号无效"); }
        var existing=readByRequest(user,request);
        if (!existing.isEmpty()) return existing.getFirst();

        Http.require(in.storeId()!=null && in.dishId()!=null,"请选择店铺和菜品");
        String mode=Http.option(in.mode(),Stores.MODES,"就餐方式");
        String mealTime=Http.option(in.mealType(),TIMES,"餐次");
        var store=stores.find(user,in.storeId());
        Http.require(store.mode().equals(mode),"就餐方式与店铺不符");
        var dish=store.dishes().stream().filter(d->d.id()==in.dishId()).findFirst().orElseThrow(Http::missing);
        Instant now=Instant.now();
        Http.require(in.eatenAt()!=null && in.eatenAt()>=now.minusSeconds(366L*86400).toEpochMilli() &&
            in.eatenAt()<=now.plusSeconds(300).toEpochMilli(),"就餐日期有误");
        int food=Http.whole(in.foodCents(),0,99900,true,"菜价");
        int delivery=Http.whole(in.deliveryCents(),0,99900,true,"配送费");
        Http.require(mode.equals("DELIVERY") || delivery==0,"堂食配送费应为零");
        int grams=Http.whole(in.grams(),1,3000,true,"估算克重");
        String estimate=Http.option(in.estimateMethod(),METHODS,"估量方式");
        Double supplied=Http.decimal(in.kcal(),0,9000,false,"估算热量");
        double ratio=dish.standardGrams()==null?0:1.0*grams/dish.standardGrams();
        Double energy=supplied!=null ? supplied : scale(dish.kcal(),ratio);
        Http.decimal(energy,0,9000,true,"请确认估算热量");
        Photo photo=validateImage(upload);
        db.update("""
            INSERT INTO meals(user_id,request_id,eaten_at,meal_type,mode,store_id,store_name,store_source,dish_id,dish_name,
              food_cents,delivery_cents,grams,kcal,protein,carbs,fat,fiber,estimate_method,photo,photo_type)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            ON DUPLICATE KEY UPDATE id=id
            """,user,request,Timestamp.from(Instant.ofEpochMilli(in.eatenAt())),mealTime,mode,
            store.id(),store.name(),store.source(),dish.id(),dish.name(),food,delivery,grams,energy,
            scale(dish.protein(),ratio),scale(dish.carbs(),ratio),scale(dish.fat(),ratio),scale(dish.fiber(),ratio),
            estimate,photo.data(),photo.type());
        return db.query(ENTRIES+" WHERE user_id=? AND request_id=? FOR UPDATE",readEntry,user,request).getFirst();
    }

    private List<Entry> readByRequest(long user,String request) {
        return db.query(ENTRIES+" WHERE user_id=? AND request_id=?",readEntry,user,request);
    }

    Stats stats(long user,int days) {
        validateDays(days);
        LocalDate now=LocalDate.now(ZONE);
        LocalDate monday=now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        var settings=profiles.get(user);
        Range today=sum(user,now,now.plusDays(1));
        return new Stats(days,now.toString(),monday.toString(),settings.dailyBudgetCents()-today.spendCents(),
            settings.dailyBudgetCents()>0,today,sum(user,monday,now.plusDays(1)),
            sum(user,now.minusDays(days-1),now.plusDays(1)),Profiles.targets(settings.person()));
    }

    private Range sum(long user,LocalDate from,LocalDate to) {
        return db.queryForObject("""
            SELECT COUNT(*),COALESCE(SUM(food_cents+delivery_cents),0),COALESCE(SUM(kcal),0),
              COALESCE(SUM(protein),0),COALESCE(SUM(fiber),0),COUNT(*)-COUNT(protein),COUNT(*)-COUNT(fiber)
            FROM meals WHERE user_id=? AND eaten_at>=? AND eaten_at<?
            """,(r,n)->new Range(r.getInt(1),r.getInt(2),r.getDouble(3),r.getDouble(4),r.getDouble(5),r.getInt(6),r.getInt(7)),
            user,atStart(from),atStart(to));
    }

    Photo photo(long user,long id) {
        var found=db.query("SELECT photo,photo_type FROM meals WHERE id=? AND user_id=?",
            (r,n)->new Photo(r.getBytes(1),r.getString(2)),id,user);
        if(found.isEmpty()) throw Http.missing();
        return found.getFirst();
    }

    private static Double scale(Double amount,double ratio) {
        return amount==null || ratio==0?null:amount*ratio;
    }

    private static Photo validateImage(MultipartFile file) throws IOException {
        Http.require(!file.isEmpty(),"请上传餐食照片");
        byte[] bytes=file.getBytes();
        try (var stream=ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
            var readers=ImageIO.getImageReaders(stream);
            Http.require(readers.hasNext(),"照片格式无效");
            var reader=readers.next();
            try {
                reader.setInput(stream,true,true);
                String format=reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                Http.require(format.equals("jpeg") || format.equals("png"),"请上传 JPG 或 PNG 照片");
                int width=reader.getWidth(0), height=reader.getHeight(0);
                Http.require(width>0 && height>0 && ((long)width*height)<=16_000_000,"照片尺寸过大");
                reader.read(0);
                return new Photo(bytes,format.equals("png")?"image/png":"image/jpeg");
            } finally { reader.dispose(); }
        } catch (javax.imageio.IIOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"无法读取照片");
        }
    }

    private static void validateDays(int days) { Http.require(days==7 || days==30,"days 支持 7 或 30"); }
    private static Timestamp atStart(LocalDate day) { return Timestamp.from(day.atStartOfDay(ZONE).toInstant()); }
}
