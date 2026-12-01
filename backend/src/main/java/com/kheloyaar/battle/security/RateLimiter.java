package com.kheloyaar.battle.security;

import com.kheloyaar.battle.common.GameException;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RateLimiter {
    private record Bucket(long reset,int count) {}
    private final ConcurrentHashMap<String,Bucket> buckets=new ConcurrentHashMap<>();
    private final Clock clock;
    public RateLimiter(Clock clock) {this.clock=clock;}
    public void check(String key,int limit,int seconds) {
        long now=clock.millis();
        if(buckets.size()>20000 && !buckets.containsKey(key))throw limited();
        buckets.compute(key,(k,b)->{
            if(b==null || now>=b.reset())return new Bucket(now+seconds*1000L,1);
            if(b.count()>=limit)throw limited();return new Bucket(b.reset(),b.count()+1);
        });
    }
    private GameException limited() {return new GameException(HttpStatus.TOO_MANY_REQUESTS,"RATE_LIMITED","Too many requests. Please wait a moment.");}
    @Scheduled(fixedDelay=60000) public void cleanup(){buckets.entrySet().removeIf(e->e.getValue().reset()<clock.millis());}
}
