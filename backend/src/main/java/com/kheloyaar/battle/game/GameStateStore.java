package com.kheloyaar.battle.game;

import com.kheloyaar.battle.room.Room;
import java.util.Collection;

/** A distributed implementation also requires a distributed serialized command/lease boundary. */
public interface GameStateStore {
    Room get(String code);
    boolean add(Room room);
    void remove(Room room);
    Collection<Room> rooms();
}
