"use client";
import { useCallback, useEffect, useRef, useState } from "react";
import { roomRemoval } from "../../shared/room-removal";
import { setReportContext } from "../../shared/report-context";
import { Client } from "@stomp/stompjs";
import { ApiError, loadGuest, moveId, request, socketUrl } from "./api";
import type { Move, GameEvent, Guest, Snapshot } from "./types";

export function useUtttRoom(code: string) {
  const [guest, setGuest] = useState<Guest | null>(null), [loaded, setLoaded] = useState(false);
  const [state, setState] = useState<Snapshot | null>(null), [error, setError] = useState("");
  const [connection, setConnection] = useState<"connecting" | "live" | "reconnecting" | "expired">("connecting");
  const [pending, setPending] = useState<(Move & { id: string }) | null>(null), [offset, setOffset] = useState(0);
  const client = useRef<Client | null>(null), current = useRef<Snapshot | null>(null), pendingId = useRef<string | null>(null);
  const resync = useRef<() => Promise<void>>(async () => {});
  useEffect(() => {
    let active = true;
    const restore = () => { if (active) { setGuest(loadGuest(code)); setLoaded(true); } };
    Promise.resolve().then(restore); window.addEventListener("uttt-session", restore);
    return () => { active = false; window.removeEventListener("uttt-session", restore); };
  }, [code]);
  useEffect(() => {
    if (!guest) return;
    let active = true, refreshing = false;
    current.current = null; pendingId.current = null;
    const removal = roomRemoval({code,game:"ultimate-tic-tac-toe",namespace:"uttt",dispose:()=>{active=false;client.current=null;current.current=null;pendingId.current=null;resync.current=async()=>{};setPending(null);setState(null);setGuest(null);void stomp.deactivate();}});
    function accept(next: Snapshot, checkGap = true) {
      if (!active || next.roomCode !== code || (current.current && next.version < current.current.version)) return;
      const gap = current.current && next.version > current.current.version + 1;
      if (next.version > (current.current?.version ?? -1)) { pendingId.current = null; setPending(null); }
      current.current = next; setState(next);
      setReportContext({ gameType: "ULTIMATE_TIC_TAC_TOE", roomCode: code, matchId: next.gameId ?? null, questionId: null, questionText: null, players: next.players.filter(p => !p.left).map(p => ({ id: p.id, name: p.name })), selfId: guest?.playerId ?? null });
      if (gap && checkGap) void refresh();
    }
    async function refresh() {
      if (refreshing || !guest) return; refreshing = true;
      try {
        const start = Date.now(); const restored = await request<Snapshot>(`/rooms/${code}`, "GET", undefined, guest.token);
        if (!active) return;
        setOffset(Date.parse(restored.serverTime) - (start + Date.now()) / 2); accept(restored, false);
        pendingId.current = null; setPending(null);
      } catch (e) {
        if (!active || removal.error(e)) return; setError(e instanceof Error ? e.message : "Could not restore this room.");
        if (e instanceof ApiError && [400,401,403,404].includes(e.status)) { setConnection("expired"); void stomp.deactivate(); }
      } finally { refreshing = false; }
    }
    const stomp = new Client({ brokerURL: socketUrl(), connectHeaders: { Authorization: `Bearer ${guest.token}` },
      reconnectDelay: 2000, heartbeatIncoming: 10000, heartbeatOutgoing: 10000, connectionTimeout: 10000, discardWebsocketOnCommFailure: true,
      onConnect: async () => {
        if (!active) return;
        const receive = (body: string) => {
          if (!active) return;
          const event = JSON.parse(body) as GameEvent;
          if (removal.event(event)) return;
          if (event.state) accept(event.state);
          if (event.type === "MOVE_REJECTED") { pendingId.current = null; setPending(null); setError(event.data?.message || "Move rejected. Refreshing the board."); void refresh(); }
          if (event.data?.clientMoveId === pendingId.current) { pendingId.current = null; setPending(null); }
          if (event.type === "ROOM_EXPIRED") { setConnection("expired"); setError("This room expired. Create a new room to play again."); void stomp.deactivate(); }
        };
        stomp.subscribe(`/topic/rooms/${code}`, message => receive(message.body));
        stomp.subscribe("/user/queue/game-events", message => receive(message.body));
        setConnection("live"); setError(""); await refresh();
      },
      onWebSocketClose: () => { if (active) { setConnection(value => value === "expired" ? value : "reconnecting"); pendingId.current = null; setPending(null); } },
      onStompError: async () => { await refresh(); if (active) { setError("This session could not reconnect. Return to the game page to join a new room."); setConnection("expired"); void stomp.deactivate(); } },
    });
    client.current = stomp; resync.current = refresh; stomp.activate();
    return () => { active = false; client.current = null; setReportContext(null); void stomp.deactivate(); };
  }, [code, guest]);
  useEffect(() => {
    if (!pending) return;
    const id = window.setTimeout(() => { setError("Checking your move with the server…"); void resync.current(); }, 5000);
    return () => window.clearTimeout(id);
  }, [pending]);
  const command = useCallback((action: string, payload: unknown = {}) => {
    if (connection !== "live" || !client.current?.connected) { setError("Wait for your connection to return."); return false; }
    setError(""); client.current.publish({ destination: `/app/rooms/${code}/${action}`, body: JSON.stringify(payload) }); return true;
  }, [code, connection]);
  function move(target: Move) {
    const view = current.current;
    if (pendingId.current || view?.status !== "IN_PROGRESS" || view.currentPlayerId !== guest?.playerId) return;
    const id = moveId();
    if (command("ultimate-tic-tac-toe/move", { ...target, gameId: view.gameId, clientMoveId: id, expectedVersion: view.version })) { pendingId.current = id; setPending({ ...target, id }); }
  }
  return { guest, loaded, state, error, setError, connection, pending, offset, move, command };
}
