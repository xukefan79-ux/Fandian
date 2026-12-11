package com.fandian.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/profile")
class ProfileApi {
    private final Profiles profiles;
    ProfileApi(Profiles profiles) { this.profiles = profiles; }

    record PersonChange(Profiles.Person expected, Profiles.Person person, boolean confirmed) {}

    @PutMapping("/person")
    Profiles.Settings confirm(@RequestAttribute("uid") long user, @RequestBody PersonChange change) {
        Http.require(change.confirmed() && change.person()!=null, "请先核对并确认新的营养档案");
        return profiles.confirmPerson(user,change.expected(),change.person());
    }

    @GetMapping
    Profiles.Settings get(@RequestAttribute("uid") long user) { return profiles.get(user); }
    @PutMapping
    Profiles.Settings put(@RequestAttribute("uid") long user, @RequestBody Profiles.Settings settings) {
        return profiles.save(user, settings);
    }
}

@Service
class Profiles {
    record Person(Integer age, Double heightCm, Double weightKg, String sex, String activity) {}
    record Settings(Person person, int budgetCents, int dailyBudgetCents, int walkMinutes, int deliveryMinutes,
        int maxDeliveryCents, String preference, List<String> avoid) {}
    record Targets(long restingKcal, long dailyKcal, long proteinG, long fiberG) {}
    private static final List<String> LEVELS = List.of("INACTIVE","LOW","ACTIVE","VERY_ACTIVE");
    private static final Settings INITIAL = new Settings(null,2000,0,10,45,600,"",List.of());
    private final JdbcTemplate db;
    private final ObjectMapper json;
    Profiles(JdbcTemplate db, ObjectMapper json) { this.db=db; this.json=json; }

    Settings get(long user) {
        String stored = db.queryForObject("SELECT profile_json FROM users WHERE id=?",String.class,user);
        return decode(stored);
    }

    @org.springframework.transaction.annotation.Transactional
    public Settings confirmPerson(long user, Person expected, Person next) {
        String stored=db.queryForObject("SELECT profile_json FROM users WHERE id=? FOR UPDATE",String.class,user);
        Settings latest=decode(stored);
        if (next.equals(latest.person())) return latest;
        if (!java.util.Objects.equals(expected,latest.person()))
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT,"档案已由另一端修改，请核对最新资料");
        return save(user,new Settings(next,latest.budgetCents(),latest.dailyBudgetCents(),latest.walkMinutes(),
            latest.deliveryMinutes(),latest.maxDeliveryCents(),latest.preference(),latest.avoid()));
    }

    private Settings decode(String stored) {
        if (stored==null) return INITIAL;
        try { return json.readValue(stored,Settings.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Invalid saved settings",e); }
    }

    Settings save(long user, Settings in) {
        Person person = in.person();
        if (person != null) {
            Http.whole(person.age(),19,100,true,"年龄");
            Http.decimal(person.heightCm(),120,230,true,"身高");
            Http.decimal(person.weightKg(),35,250,true,"体重");
            Http.option(person.sex(), Set.of("MALE","FEMALE"),"公式性别参数");
            Http.option(person.activity(), Set.copyOf(LEVELS),"活动量");
        }
        Http.whole(in.budgetCents(),0,99900,true,"单餐预算");
        Http.whole(in.dailyBudgetCents(),0,99900,true,"每日预算");
        Http.whole(in.walkMinutes(),0,180,true,"步行时间");
        Http.whole(in.deliveryMinutes(),1,240,true,"送达时间");
        Http.whole(in.maxDeliveryCents(),0,99900,true,"配送费上限");
        Http.text(in.preference(),20,false,"口味");
        List<String> avoid = in.avoid() == null ? List.of() : in.avoid();
        Http.require(avoid.size() <= 20,"忌口最多填写 20 项");
        var out = new Settings(person,in.budgetCents(),in.dailyBudgetCents(),in.walkMinutes(),in.deliveryMinutes(),in.maxDeliveryCents(),
            in.preference()==null?"":in.preference().strip(),avoid.stream().map(x -> Http.text(x,30,true,"忌口")).distinct().toList());
        try {
            db.update("UPDATE users SET profile_json=? WHERE id=?",json.writeValueAsString(out),user);
            return out;
        } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    // Mifflin–St Jeor resting estimate, as used by MacroChef. Default daily target
    // uses the independent National Academies DRI for Energy (2023), Table 5-16.
    static Targets targets(Person p) {
        if (p == null) return null;
        boolean man=p.sex().equals("MALE");
        int i=LEVELS.indexOf(p.activity());
        double[][] male={{753.07,6.50,14.10},{581.47,8.30,14.94},{1004.82,6.52,15.91},{-517.88,15.61,19.11}};
        double[][] female={{584.90,5.72,11.71},{575.77,6.60,12.14},{710.25,6.54,12.34},{511.83,9.07,12.56}};
        double[] c=(man?male:female)[i];
        double daily=c[0]-(man?10.83:7.01)*p.age()+c[1]*p.heightCm()+c[2]*p.weightKg();
        double resting=10*p.weightKg()+6.25*p.heightCm()-5*p.age()+(man?5:-161);
        return new Targets(Math.round(resting),Math.round(daily),Math.round(0.8*p.weightKg()),Math.round(14*daily/1000));
    }
}
