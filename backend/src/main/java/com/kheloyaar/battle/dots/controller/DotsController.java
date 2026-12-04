package com.kheloyaar.battle.dots.controller;

import com.kheloyaar.battle.dots.dto.DotsView;
import com.kheloyaar.battle.dots.model.DotsSettings;
import com.kheloyaar.battle.dots.service.*;
import com.kheloyaar.battle.player.PlayerSessionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/dots-and-boxes")
public class DotsController {
    private final DotsService games;
    private final PlayerSessionService sessions;
    private final DotsResults results;
    public DotsController(DotsService games,PlayerSessionService sessions,DotsResults results){this.games=games;this.sessions=sessions;this.results=results;}
    @org.springframework.beans.factory.annotation.Autowired private com.kheloyaar.battle.player.GuestIdentityService identities;
    public record Create(@NotBlank @Size(max=24) String name,@NotBlank String avatar,@NotNull DotsSettings settings) {}
    public record Join(@NotBlank @Size(max=24) String name,@NotBlank String avatar) {}
    @PostMapping("/rooms") @ResponseStatus(HttpStatus.CREATED)
    public DotsService.Registration create(@Valid @RequestBody Create body,@RequestHeader(value="X-Guest-Token",required=false)String identity){return games.create(body.name(),body.avatar(),body.settings(),identities.roomEntry(identity));}
    @PostMapping("/rooms/{code}/join") @ResponseStatus(HttpStatus.CREATED)
    public DotsService.Registration join(@PathVariable String code,@Valid @RequestBody Join body,@RequestHeader(value="X-Guest-Token",required=false)String identity){return games.join(code,body.name(),body.avatar(),identities.roomEntry(identity));}
    @GetMapping("/rooms/{code}")
    public DotsView get(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){return games.snapshot(code,sessions.authenticate(token));}
    @PatchMapping("/rooms/{code}/settings")
    public DotsView settings(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token,@RequestBody DotsSettings settings){return games.settings(code,sessions.authenticate(token),settings);}
    @PostMapping("/rooms/{code}/leave") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){games.leave(code,sessions.authenticate(token));}
    @GetMapping("/games/{id}")
    public DotsView game(@PathVariable UUID id,@RequestHeader(value="Authorization",required=false)String token){return games.game(id,sessions.authenticate(token));}
    @GetMapping("/games/{id}/results")
    public DotsView result(@PathVariable UUID id,@RequestHeader(value="Authorization",required=false)String token){return results.read(id,sessions.authenticate(token));}
}
