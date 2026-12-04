package com.kheloyaar.battle.rapidfire.controller;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.game.*;
import com.kheloyaar.battle.rapidfire.dto.RapidFireView;
import com.kheloyaar.battle.rapidfire.model.RapidFireSettings;
import com.kheloyaar.battle.rapidfire.question.RapidFireQuestionService;
import com.kheloyaar.battle.rapidfire.service.RapidFireProviders;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.room.Room;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/rapid-fire")
public class RapidFireController {
    private final GameService games;private final PlayerSessionService sessions;private final RapidFireProviders providers;private final ResultService results;private final RapidFireQuestionService questions;private final Clock clock;
    public RapidFireController(GameService games,PlayerSessionService sessions,RapidFireProviders providers,ResultService results,RapidFireQuestionService questions,Clock clock){this.games=games;this.sessions=sessions;this.providers=providers;this.results=results;this.questions=questions;this.clock=clock;}
    @org.springframework.beans.factory.annotation.Autowired private com.kheloyaar.battle.player.GuestIdentityService identities;
    public record Create(@NotBlank @Size(max=24)String name,@NotBlank String avatar,@NotNull RapidFireSettings settings){}
    public record Join(@NotBlank @Size(max=24)String name,@NotBlank String avatar){}
    public record Registration(String token,UUID playerId,Instant expiresAt,RapidFireView state){}
    public record Reconnect(RapidFireView state,UUID selectedOptionId,boolean submitted){}
    private Room room(String code){var r=games.room(code);if(!r.gameType().equals("RAPID_FIRE"))throw GameException.missing();return r;}
    private Registration registration(GameService.Registration reg){var r=room(reg.state().roomCode());synchronized(r){return new Registration(reg.token(),reg.playerId(),reg.expiresAt(),RapidFireView.of(r,clock.instant()));}}
    @PostMapping("/rooms") @ResponseStatus(HttpStatus.CREATED) public Registration create(@Valid @RequestBody Create b,@RequestHeader(value="X-Guest-Token",required=false)String identity){return registration(games.create(b.name(),b.avatar(),b.settings().quiz(),providers.create(b.settings()),identities.roomEntry(identity)));}
    @PostMapping("/rooms/{code}/join") @ResponseStatus(HttpStatus.CREATED) public Registration join(@PathVariable String code,@Valid @RequestBody Join b,@RequestHeader(value="X-Guest-Token",required=false)String identity){room(code);return registration(games.join(code,b.name(),b.avatar(),identities.roomEntry(identity)));}
    @GetMapping("/rooms/{code}") public RapidFireView get(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){var r=room(code);synchronized(r){games.member(r,sessions.authenticate(token));return RapidFireView.of(r,clock.instant());}}
    @PostMapping("/rooms/{code}/reconnect") public Reconnect reconnect(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){var r=room(code);synchronized(r){var restored=games.reconnect(code,sessions.authenticate(token));return new Reconnect(RapidFireView.of(r,clock.instant()),restored.selectedOptionId(),restored.submitted());}}
    @PatchMapping("/rooms/{code}/settings") public RapidFireView settings(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token,@RequestBody RapidFireSettings b){room(code);games.settings(code,sessions.authenticate(token),b.quiz(),providers.create(b));return get(code,token);}
    @PostMapping("/rooms/{code}/leave") @ResponseStatus(HttpStatus.NO_CONTENT) public void leave(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){room(code);games.leave(code,sessions.authenticate(token));}
    @GetMapping("/categories") public List<RapidFireQuestionService.CategoryInfo> categories(){return questions.categories();}
    @GetMapping("/games/{id}/results") public RapidFireView results(@PathVariable UUID id,@RequestHeader(value="Authorization",required=false)String token){return results.readRapidFire(id,sessions.authenticate(token));}
}
