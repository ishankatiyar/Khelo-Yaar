package com.kheloyaar.battle.codebreaker.controller;
import com.kheloyaar.battle.codebreaker.model.CodeSettings;
import com.kheloyaar.battle.codebreaker.dto.CodeView;
import com.kheloyaar.battle.codebreaker.service.*;
import com.kheloyaar.battle.player.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/code-breaker")
public class CodeController {
    private final CodeService games;private final PlayerSessionService sessions;private final GuestIdentityService identities;private final CodeResults results;
    public CodeController(CodeService games,PlayerSessionService sessions,GuestIdentityService identities,CodeResults results){this.games=games;this.sessions=sessions;this.identities=identities;this.results=results;}
    public record Create(@NotBlank @Size(max=24)String name,@NotBlank String avatar,@NotNull CodeSettings settings){}
    public record Join(@NotBlank @Size(max=24)String name,@NotBlank String avatar){}
    @PostMapping("/rooms") @ResponseStatus(HttpStatus.CREATED) public CodeService.Registration create(@Valid @RequestBody Create b,@RequestHeader(value="X-Guest-Token",required=false)String identity){return games.create(b.name(),b.avatar(),b.settings(),identities.roomEntry(identity));}
    @PostMapping("/rooms/{code}/join") @ResponseStatus(HttpStatus.CREATED) public CodeService.Registration join(@PathVariable String code,@Valid @RequestBody Join b,@RequestHeader(value="X-Guest-Token",required=false)String identity){return games.join(code,b.name(),b.avatar(),identities.roomEntry(identity));}
    @GetMapping("/rooms/{code}") public CodeView get(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){return games.snapshot(code,sessions.authenticate(token));}
    @PatchMapping("/rooms/{code}/settings") public CodeView settings(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token,@RequestBody CodeSettings b){return games.settings(code,sessions.authenticate(token),b);}
    @PostMapping("/rooms/{code}/leave") @ResponseStatus(HttpStatus.NO_CONTENT) public void leave(@PathVariable String code,@RequestHeader(value="Authorization",required=false)String token){games.leave(code,sessions.authenticate(token));}
    @GetMapping("/games/{id}/results") public CodeView result(@PathVariable UUID id,@RequestHeader(value="Authorization",required=false)String token){return results.read(id,sessions.authenticate(token));}
}
