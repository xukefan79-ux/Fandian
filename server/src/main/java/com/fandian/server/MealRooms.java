package com.fandian.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/rooms")
class RoomApi {
    private final MealRooms rooms;
    RoomApi(MealRooms rooms) { this.rooms=rooms; }
    record Name(String title) {}
    record Invitation(String code) {}
    record Candidate(String shop,String dish,String spec) {}
    record Vote(Long choiceId,Long expectedChoiceId) {}
    record Close(Integer expectedBallots,boolean acceptPartial) {}
    record Card(Integer number) {}

    @GetMapping List<MealRooms.Summary> list(@RequestAttribute("uid") long user) { return rooms.list(user); }
    @GetMapping("/{id}") MealRooms.View read(@RequestAttribute("uid") long user,@PathVariable UUID id) { return rooms.read(user,id); }
    @PutMapping("/{id}") MealRooms.View create(@RequestAttribute("uid") long user,@PathVariable UUID id,@RequestBody Name name) {
        return rooms.create(user,id,name.title());
    }
    @PostMapping("/join") MealRooms.View join(@RequestAttribute("uid") long user,@RequestBody Invitation invite) {
        return rooms.join(user,invite.code());
    }
    @PostMapping("/{id}/candidates") MealRooms.View propose(@RequestAttribute("uid") long user,@PathVariable UUID id,@RequestBody Candidate item) {
        return rooms.propose(user,id,item);
    }
    @PostMapping("/{id}/start") MealRooms.View start(@RequestAttribute("uid") long user,@PathVariable UUID id) {
        return rooms.start(user,id);
    }
    @PutMapping("/{id}/vote") MealRooms.View vote(@RequestAttribute("uid") long user,@PathVariable UUID id,@RequestBody Vote vote) {
        return rooms.vote(user,id,vote);
    }
    @PostMapping("/{id}/close") MealRooms.View close(@RequestAttribute("uid") long user,@PathVariable UUID id,@RequestBody Close close) {
        return rooms.close(user,id,close);
    }
    @PostMapping("/{id}/draw") MealRooms.View draw(@RequestAttribute("uid") long user,@PathVariable UUID id,@RequestBody Card card) {
        return rooms.draw(user,id,card.number());
    }
}

@Service
@Transactional
class MealRooms {
    record Summary(String id,String title,String phase,long expiresAt) {}
    record Choice(long id,String shop,String dish,String spec,int votes) {}
    record View(String id,String title,String phase,long expiresAt,boolean owner,String joinCode,int members,
                int ballots,Long myChoice,List<Choice> choices,List<Long> tiedChoices,Long winnerId,Integer chosenCard) {}
    private record Room(String id,String code,long owner,String title,String phase,long expires,Long winner,
                        String sealed,Integer card) {
        String visiblePhase() {
            return !"DONE".equals(phase) && expires<=System.currentTimeMillis() ? "EXPIRED" : phase;
        }
    }

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final SecureRandom random=new SecureRandom();
    MealRooms(JdbcTemplate db,ObjectMapper json) { this.db=db;this.json=json; }

    private Room row(ResultSet rs,int ignored) throws SQLException {
        return new Room(rs.getString("id"),rs.getString("join_code"),rs.getLong("owner_id"),rs.getString("title"),
            rs.getString("phase"),rs.getLong("expires_ms"),rs.getObject("winner_id",Long.class),
            rs.getString("sealed_draw"),rs.getObject("chosen_card",Integer.class));
    }

    private Room room(UUID id,boolean lock) {
        return db.query("SELECT * FROM meal_rooms WHERE id=?"+(lock?" FOR UPDATE":""),this::row,id.toString())
            .stream().findFirst().orElseThrow(Http::missing);
    }

    private static void check(boolean condition,String message) {
        if(!condition)throw new ResponseStatusException(HttpStatus.CONFLICT,message);
    }

    private boolean member(Room r,long user) {
        return count("SELECT COUNT(*) FROM room_members WHERE room_id=? AND user_id=?",r.id,user)>0;
    }
    private int count(String sql,Object... args) { return db.queryForObject(sql,Integer.class,args); }
    private void owner(Room r,long user) {
        if(r.owner!=user)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"此步骤由房主操作");
    }
    private Room memberRoom(long user,UUID id) {
        Room r=room(id,true);
        if(!member(r,user))throw Http.missing();
        return r;
    }
    private void phase(Room r,String expected) {
        check(expected.equals(r.visiblePhase()),"房间状态已变化，请刷新后继续");
    }

    private List<Choice> choices(Room r) {
        return db.query("""
            SELECT c.id,c.shop,c.dish,c.spec,COUNT(m.choice_id) AS votes
            FROM room_candidates c LEFT JOIN room_members m ON m.room_id=c.room_id AND m.choice_id=c.id
            WHERE c.room_id=? GROUP BY c.id,c.shop,c.dish,c.spec ORDER BY c.id
            """,(rs,i)->new Choice(rs.getLong("id"),rs.getString("shop"),rs.getString("dish"),
                rs.getString("spec"),rs.getInt("votes")),r.id);
    }
    private List<Long> leaders(List<Choice> choices) {
        int high=choices.stream().mapToInt(Choice::votes).max().orElse(0);
        return choices.stream().filter(c->high>0 && c.votes==high).map(Choice::id).toList();
    }

    private View view(Room r,long user) {
        List<Choice> choices=choices(r);
        Long mine=db.queryForObject("SELECT choice_id FROM room_members WHERE room_id=? AND user_id=?",Long.class,r.id,user);
        return new View(r.id,r.title,r.visiblePhase(),r.expires,r.owner==user,
            "COLLECTING".equals(r.visiblePhase())?r.code:null,count("SELECT COUNT(*) FROM room_members WHERE room_id=?",r.id),
            choices.stream().mapToInt(Choice::votes).sum(),mine,choices,
            r.sealed==null?List.of():leaders(choices),r.winner,r.card);
    }

    @Transactional(readOnly=true)
    public List<Summary> list(long user) {
        return db.query("""
            SELECT r.* FROM meal_rooms r JOIN room_members m ON m.room_id=r.id
            WHERE m.user_id=? ORDER BY r.expires_ms DESC,r.id DESC LIMIT 50
            """,(rs,i)->{Room r=row(rs,i);return new Summary(r.id,r.title,r.visiblePhase(),r.expires);},user);
    }
    @Transactional(readOnly=true)
    public View read(long user,UUID id) {
        Room r=room(id,false);
        if(!member(r,user))throw Http.missing();
        return view(r,user);
    }
    public View create(long user,UUID id,String title) {
        title=Http.text(title,60,true,"房间名称");
        String code=HexFormat.of().formatHex(random.generateSeed(8));
        db.update("""
            INSERT INTO meal_rooms(id,join_code,owner_id,title,expires_ms) VALUES(?,?,?,?,?)
            ON DUPLICATE KEY UPDATE id=meal_rooms.id
            """,id.toString(),code,user,title,System.currentTimeMillis()+Duration.ofHours(24).toMillis());
        Room r=room(id,true);
        check(r.owner==user && r.title.equals(title),"房间编号已使用");
        if(!member(r,user))db.update("INSERT INTO room_members(room_id,user_id) VALUES(?,?)",r.id,user);
        return view(r,user);
    }
    public View join(long user,String input) {
        String code=Http.text(input,16,true,"房间码").toLowerCase(Locale.ROOT);
        if(!code.matches("[a-f0-9]{16}"))throw Http.missing();
        Room r=db.query("SELECT * FROM meal_rooms WHERE join_code=? FOR UPDATE",this::row,code)
            .stream().findFirst().orElseThrow(Http::missing);
        if(!member(r,user)) {
            phase(r,"COLLECTING");
            check(count("SELECT COUNT(*) FROM room_members WHERE room_id=?",r.id)<20,"房间已满");
            db.update("INSERT INTO room_members(room_id,user_id) VALUES(?,?)",r.id,user);
        }
        return view(r,user);
    }
    private String field(String raw,int max,boolean required,String label) {
        String normalized=Normalizer.normalize(raw==null?"":raw,Normalizer.Form.NFKC).strip().replaceAll("(?U)\\s+"," ");
        Http.require(normalized.codePoints().noneMatch(Character::isISOControl),label+"含无效字符");
        return Http.text(normalized,max,required,label);
    }
    private String key(String... fields) {
        try {
            byte[] normalized=String.join("\u001f",fields).toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized));
        } catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public View propose(long user,UUID id,RoomApi.Candidate item) {
        Room r=memberRoom(user,id);
        String shop=field(item.shop(),80,true,"店铺或窗口");
        String dish=field(item.dish(),80,true,"菜名");
        String spec=field(item.spec(),60,false,"规格");
        String key=key(shop,dish,spec);
        if(count("SELECT COUNT(*) FROM room_candidates WHERE room_id=? AND candidate_key=?",r.id,key)>0)return view(r,user);
        phase(r,"COLLECTING");
        check(count("SELECT COUNT(*) FROM room_candidates WHERE room_id=?",r.id)<40,"本房间最多 40 个候选");
        db.update("INSERT INTO room_candidates(room_id,shop,dish,spec,candidate_key) VALUES(?,?,?,?,?)",r.id,shop,dish,spec,key);
        return view(r,user);
    }
    public View start(long user,UUID id) {
        Room r=memberRoom(user,id);
        owner(r,user);
        if(!"COLLECTING".equals(r.phase))return view(r,user);
        phase(r,"COLLECTING");
        check(count("SELECT COUNT(*) FROM room_members WHERE room_id=?",r.id)>=2,"还需要一位同学加入");
        check(count("SELECT COUNT(*) FROM room_candidates WHERE room_id=?",r.id)>=2,"请先添加两个不同候选");
        db.update("UPDATE meal_rooms SET phase='VOTING' WHERE id=?",r.id);
        return view(room(id,true),user);
    }
    public View vote(long user,UUID id,RoomApi.Vote vote) {
        Room r=memberRoom(user,id);
        Http.require(vote.choiceId()!=null,"请选择一个候选");
        Long old=db.queryForObject("SELECT choice_id FROM room_members WHERE room_id=? AND user_id=?",Long.class,r.id,user);
        if(Objects.equals(old,vote.choiceId()))return view(r,user);
        phase(r,"VOTING");
        check(Objects.equals(old,vote.expectedChoiceId()),"另一端已改票，请刷新再确认");
        Http.require(count("SELECT COUNT(*) FROM room_candidates WHERE room_id=? AND id=?",r.id,vote.choiceId())==1,"候选不在本房间");
        db.update("UPDATE room_members SET choice_id=? WHERE room_id=? AND user_id=?",vote.choiceId(),r.id,user);
        return view(r,user);
    }
    public View close(long user,UUID id,RoomApi.Close request) {
        Room r=memberRoom(user,id);
        owner(r,user);
        if("DONE".equals(r.phase)||"DRAW".equals(r.phase))return view(r,user);
        phase(r,"VOTING");
        View current=view(r,user);
        check(current.ballots>0,"至少需要一票");
        check(Objects.equals(request.expectedBallots(),current.ballots),"投票数量已变化，请重新核对");
        check(current.ballots==current.members || request.acceptPartial(),"还有成员未投票，提前结束需要确认");
        List<Long> tied=new ArrayList<>(leaders(current.choices));
        if(tied.size()==1) {
            db.update("UPDATE meal_rooms SET phase='DONE',winner_id=? WHERE id=?",tied.get(0),r.id);
        } else {
            Collections.shuffle(tied,random);
            try {
                db.update("UPDATE meal_rooms SET phase='DRAW',sealed_draw=? WHERE id=?",json.writeValueAsString(tied),r.id);
            } catch(JsonProcessingException e) { throw new IllegalStateException(e); }
        }
        return view(room(id,true),user);
    }
    public View draw(long user,UUID id,Integer card) {
        Room r=memberRoom(user,id);
        if("DONE".equals(r.phase) && r.card!=null)return view(r,user);
        phase(r,"DRAW");
        try {
            List<Long> cards=Arrays.asList(json.readValue(r.sealed,Long[].class));
            Http.whole(card,1,cards.size(),true,"签号");
            db.update("UPDATE meal_rooms SET phase='DONE',winner_id=?,chosen_card=? WHERE id=?",
                cards.get(card-1),card,r.id);
        } catch(JsonProcessingException e) { throw new IllegalStateException(e); }
        return view(room(id,true),user);
    }
}
