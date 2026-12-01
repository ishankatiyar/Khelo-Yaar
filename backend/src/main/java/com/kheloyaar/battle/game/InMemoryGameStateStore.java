package com.kheloyaar.battle.game;

import com.kheloyaar.battle.room.Room;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class InMemoryGameStateStore implements GameStateStore {
    private final Map<String,Room> rooms=new ConcurrentHashMap<>();
    public Room get(String code) {return rooms.get(code);}
    public boolean add(Room room) {return rooms.putIfAbsent(room.code,room)==null;}
    public void remove(Room room) {rooms.remove(room.code,room);}
    public Collection<Room> rooms() {return List.copyOf(rooms.values());}
}
