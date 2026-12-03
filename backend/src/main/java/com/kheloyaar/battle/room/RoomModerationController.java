package com.kheloyaar.battle.room;
import com.kheloyaar.battle.player.PlayerSessionService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/rooms")
public class RoomModerationController {
    private final RoomModerationService moderation;private final PlayerSessionService sessions;
    public RoomModerationController(RoomModerationService moderation,PlayerSessionService sessions){this.moderation=moderation;this.sessions=sessions;}
    @DeleteMapping("/{code}/players/{player}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void kick(@PathVariable String code,@PathVariable UUID player,@RequestHeader(value="Authorization",required=false)String token){moderation.kickPlayer(code,sessions.authenticate(token),player);}
}
