package com.kheloyaar.battle.player;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/guest-sessions")
public class GuestIdentityController {
    private final GuestIdentityService identities;
    public GuestIdentityController(GuestIdentityService identities){this.identities=identities;}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public GuestIdentityService.Issued create(){return identities.issue();}
}
