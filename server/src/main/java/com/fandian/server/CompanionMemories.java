package com.fandian.server;

import java.sql.ResultSet;
import java.sql.SQLException;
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
@RequestMapping("/api/companion/memories")
class CompanionMemories {
    record Content(String kind, String detail, LocalDate throughDay) {}
    record Entry(UUID id, long revision, Content content) {}
    record Change(Long baseRevision, Content content, boolean confirmed, boolean allergyConfirmed) {}
    private final JdbcTemplate db;
    private static final String SELECT =
        "SELECT memory_id,revision,kind,detail,through_day FROM companion_memories WHERE user_id=?";

    CompanionMemories(JdbcTemplate db) { this.db = db; }

    private Entry read(ResultSet row, int index) throws SQLException {
        String kind = row.getString("kind");
        var value = kind == null ? null : new Content(kind, row.getString("detail"),
            row.getObject("through_day", LocalDate.class));
        return new Entry(UUID.fromString(row.getString("memory_id")), row.getLong("revision"), value);
    }

    @GetMapping
    List<Entry> list(@RequestAttribute("uid") long user) {
        return db.query(SELECT + " AND kind IS NOT NULL ORDER BY memory_id", this::read, user);
    }

    private Entry lockEntry(long user, UUID id) {
        // Serialize changes across the user's devices, including the first insert of a new UUID.
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE", Long.class, user);
        return db.query(SELECT + " AND memory_id=? FOR UPDATE", this::read, user, id.toString())
            .stream().findFirst().orElse(null);
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "这条记忆已在其他设备更改，请重新核对。");
    }

    @Transactional
    @PutMapping("/{id}")
    Entry save(@RequestAttribute("uid") long user, @PathVariable UUID id, @RequestBody Change change) {
        Http.require(change.confirmed() && change.baseRevision() != null && change.baseRevision() >= 0 && change.content() != null,
            "请确认记忆的内容和期限");
        Content raw = change.content();
        String kind = Http.option(raw.kind(), Set.of("LIKE", "AVOID", "ALLERGY", "GOAL"), "记忆类型");
        Http.require(!kind.equals("ALLERGY") || change.allergyConfirmed(), "请单独确认过敏原");
        Http.require(!kind.equals("ALLERGY") || raw.throughDay() == null, "已确认的过敏信息需要手动修改或忘记");
        Content value = new Content(kind, Http.text(raw.detail(), 80, true, "记忆内容"), raw.throughDay());
        Entry previous = lockEntry(user, id);
        if (previous != null) {
            if (value.equals(previous.content()) && (change.baseRevision() == previous.revision()
                || change.baseRevision() == previous.revision() - 1)) return previous;
            if (previous.content() == null || change.baseRevision() != previous.revision()) throw conflict();
        } else if (change.baseRevision() != 0) throw Http.missing();
        Http.require(value.throughDay() == null || !value.throughDay().isBefore(LocalDate.now(Meals.ZONE)),
            "截止日期已过去");
        if (previous == null) {
            db.update("INSERT INTO companion_memories(user_id,memory_id,revision,kind,detail,through_day) VALUES(?,?,1,?,?,?)",
                user, id.toString(), kind, value.detail(), value.throughDay());
            return new Entry(id, 1, value);
        }
        db.update("UPDATE companion_memories SET revision=revision+1,kind=?,detail=?,through_day=? WHERE user_id=? AND memory_id=?",
            kind, value.detail(), value.throughDay(), user, id.toString());
        return new Entry(id, previous.revision() + 1, value);
    }

    @Transactional
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void forget(@RequestAttribute("uid") long user, @PathVariable UUID id, @RequestParam long baseRevision) {
        Http.require(baseRevision > 0, "缺少原始版本");
        Entry previous = lockEntry(user, id);
        if (previous == null) throw Http.missing();
        if (previous.content() == null && previous.revision() - 1 == baseRevision) return;
        if (previous.content() == null || previous.revision() != baseRevision) throw conflict();
        // Erase the content. Keep the UUID and revision so a delayed upload cannot recreate it.
        db.update("UPDATE companion_memories SET revision=revision+1,kind=NULL,detail=NULL,through_day=NULL WHERE user_id=? AND memory_id=?",
            user, id.toString());
    }
}
