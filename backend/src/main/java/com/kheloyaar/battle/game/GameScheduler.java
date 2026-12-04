package com.kheloyaar.battle.game;

import com.kheloyaar.battle.room.Room;
import jakarta.annotation.PreDestroy;
import java.time.*;
import java.util.concurrent.*;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

@Component
public class GameScheduler {
    private final ScheduledThreadPoolExecutor executor=new ScheduledThreadPoolExecutor(4);
    public GameScheduler() {executor.setRemoveOnCancelPolicy(true);}
    @Bean public static Clock clock() {return Clock.systemUTC();}
    /** Shared executor for game modules with their own aggregate/generation guards. */
    public ScheduledFuture<?> later(long milliseconds,Runnable action) {
        return executor.schedule(action,Math.max(0,milliseconds),TimeUnit.MILLISECONDS);
    }
    public void schedule(Room room,Instant deadline,Clock clock,Runnable action) {
        cancel(room); long generation=room.timerGeneration;
        room.deadline=deadline;
        room.timer=executor.schedule(()-> { synchronized(room) {
            if(room.timerGeneration!=generation) return;
            org.slf4j.MDC.put("roomCode",room.code);org.slf4j.MDC.put("gameType",room.gameType());
            try{action.run();}finally{org.slf4j.MDC.remove("roomCode");org.slf4j.MDC.remove("gameType");}
        }},Math.max(0,Duration.between(clock.instant(),deadline).toMillis()),TimeUnit.MILLISECONDS);
    }
    /** Timers waiting to fire across every game (monitoring). */
    public int pendingTasks() {return executor.getQueue().size();}
    public long completedTasks() {return executor.getCompletedTaskCount();}
    public void cancel(Room room) {room.timerGeneration++;if(room.timer!=null)room.timer.cancel(false);room.timer=null;}
    @PreDestroy public void shutdown() {executor.shutdownNow();}
}
