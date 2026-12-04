package com.kheloyaar.battle.room;

import com.kheloyaar.battle.game.*;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.question.QuestionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/bhajan-battle")
public class RoomController {
    private final GameService games;
    private final PlayerSessionService sessions;
    private final QuestionService questions;
    private final ResultService results;
    public RoomController(GameService games,PlayerSessionService sessions,QuestionService questions,ResultService results){this.games=games;this.sessions=sessions;this.questions=questions;this.results=results;}
    private void bhajan(String code){if(!games.room(code).gameType().equals("BHAJAN_BATTLE"))throw com.kheloyaar.battle.common.GameException.missing();}
    @org.springframework.beans.factory.annotation.Autowired private com.kheloyaar.battle.player.GuestIdentityService identities;
    public record Create(@NotBlank @Size(max=24) String name,@NotBlank String avatar,@NotNull @Valid RoomSettings settings) {}
    public record Join(@NotBlank @Size(max=24) String name,@NotBlank String avatar) {}
    @PostMapping("/rooms") @ResponseStatus(HttpStatus.CREATED)
    public GameService.Registration create(@Valid @RequestBody Create request,@RequestHeader(value="X-Guest-Token",required=false)String identity){return games.create(request.name(),request.avatar(),request.settings(),null,identities.roomEntry(identity));}
    @PostMapping("/rooms/{code}/join") @ResponseStatus(HttpStatus.CREATED)
    public GameService.Registration join(@PathVariable String code,@Valid @RequestBody Join request,@RequestHeader(value="X-Guest-Token",required=false)String identity){bhajan(code);return games.join(code,request.name(),request.avatar(),identities.roomEntry(identity));}
    @GetMapping("/rooms/{code}")
    public GameView get(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){bhajan(code);return games.snapshot(code,sessions.authenticate(token));}
    @PostMapping("/rooms/{code}/reconnect")
    public GameService.Reconnect reconnect(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){bhajan(code);return games.reconnect(code,sessions.authenticate(token));}
    @PatchMapping("/rooms/{code}/settings")
    public GameView settings(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token,@Valid @RequestBody RoomSettings settings){bhajan(code);var session=sessions.authenticate(token);games.settings(code,session,settings);bhajan(code);return games.snapshot(code,session);}
    @PostMapping("/rooms/{code}/leave") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){bhajan(code);games.leave(code,sessions.authenticate(token));}
    @GetMapping("/categories") public List<QuestionService.Category> categories(){return questions.categories();}
    @GetMapping("/games/{id}/results") public GameView results(@PathVariable UUID id,@RequestHeader(value="Authorization",required=false)String token){return results.read(id,sessions.authenticate(token));}
}
