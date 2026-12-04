package com.kheloyaar.battle.player;

import java.time.Instant;
import java.util.*;

/** Mutable only while holding the owning Room monitor. */
public class Player {
    public final UUID id;
    public final UUID guestId;
    public final String name;
    public final String avatar;
    public final Instant joinedAt;
    public final Set<String> sockets = new HashSet<>();
    public int score;
    public int wins;
    public boolean ready;
    public boolean left;
    public Instant disconnectedAt;
    /** True once any socket has connected; distinguishes a reconnection from the first connection. */
    public boolean everConnected;
    public Player(UUID id,String name,String avatar,Instant now) {this(id,id,name,avatar,now);}
    public Player(UUID id,UUID guestId,String name,String avatar,Instant now) {this.id=id;this.guestId=guestId==null?id:guestId;this.name=name;this.avatar=avatar;joinedAt=now;disconnectedAt=now;}
    public boolean connected() {return !left && !sockets.isEmpty();}
}
