"use client";

import { Client } from "@stomp/stompjs";
import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, loadGuest, request, socketUrl } from "./api";
import type { GameEvent, GameView, Guest } from "./types";

export function useRoom(code: string) {
  const [guest, setGuest] = useState<Guest | null>(null);
  const [loaded, setLoaded] = useState(false);
  const [state, setState] = useState<GameView | null>(null);
  const [connection, setConnection] = useState<"connecting" | "live" | "reconnecting" | "expired">("connecting");
  const [error, setError] = useState("");
  const [selection, setSelection] = useState<{ question: string; option: string } | null>(null);
  const [offset, setOffset] = useState(0);
  const client = useRef<Client | null>(null);
  const pending = useRef<string | null>(null);
  const current = useRef<GameView | null>(null);

  useEffect(() => {
    let active = true;
    const restore = () => { if (active) { setGuest(loadGuest(code)); setLoaded(true); } };
    Promise.resolve().then(restore);
    window.addEventListener("bhajan-session", restore);
    return () => { active = false; window.removeEventListener("bhajan-session", restore); };
  }, [code]);

  useEffect(() => {
    if (!guest) return;
    let active = true;
    function accept(next: GameView) {
      if (!active || (current.current && next.version < current.current.version)) return;
      if (current.current?.gameId !== next.gameId || current.current?.question?.id !== next.question?.id) { pending.current = null; setSelection(null); }
      current.current = next; setState(next);
    }
    const stomp = new Client({
      brokerURL: socketUrl(), connectHeaders: { Authorization: `Bearer ${guest.token}` },
      reconnectDelay: 2000, heartbeatIncoming: 10000, heartbeatOutgoing: 10000,
      connectionTimeout: 10000, discardWebsocketOnCommFailure: true,
      onConnect: async () => {
        if (!active) return;
        stomp.subscribe(`/topic/rooms/${code}`, message => {
          const event = JSON.parse(message.body) as GameEvent;
          if (event.state) accept(event.state);
          if (event.type === "ROOM_EXPIRED") { setError("This room has expired. Create a new bhakti circle."); setConnection("expired"); void stomp.deactivate(); }
        });
        stomp.subscribe("/user/queue/game-events", message => {
          const event = JSON.parse(message.body) as GameEvent;
          if (event.type === "ANSWER_ACCEPTED" && event.data?.questionId && event.data.optionId) setSelection({ question: event.data.questionId, option: event.data.optionId });
          if (event.type === "ANSWER_REJECTED") { setError(event.data?.message || "That action is not available right now."); }
        });
        try {
          const started = Date.now();
          const restored = await request<{ state: GameView; selectedOptionId: string | null; submitted: boolean }>(`/rooms/${code}/reconnect`, "POST", undefined, guest.token);
          if (!active) return;
          setOffset(Date.parse(restored.state.serverTime) - (started + Date.now()) / 2);
          accept(restored.state);
          if (restored.selectedOptionId && restored.state.question) { setSelection({ question: restored.state.question.id, option: restored.selectedOptionId }); pending.current = restored.state.question.id; }
          setConnection("live"); setError("");
        } catch (e) {
          if (!active) return;
          setError(e instanceof Error ? e.message : "Could not restore the room.");
          if (e instanceof ApiError && [400,401,403,404].includes(e.status)) { setConnection("expired"); void stomp.deactivate(); }
        }
      },
      onWebSocketClose: () => { if (active) setConnection(c => c === "expired" ? c : "reconnecting"); },
      onStompError: () => { if (active) { setError("The server rejected this connection. Your session may have expired; reload to retry."); setConnection("expired"); void stomp.deactivate(); } },
    });
    client.current = stomp; stomp.activate();
    return () => { active = false; client.current = null; void stomp.deactivate(); };
  }, [code, guest]);

  const command = useCallback((action: string, payload: unknown = {}) => {
    if (!client.current?.connected || connection !== "live") { setError("Reconnecting… wait for the connection to return before playing."); return false; }
    setError(""); client.current.publish({ destination: `/app/rooms/${code}/${action}`, body: JSON.stringify(payload) }); return true;
  }, [code, connection]);
  function answer(optionId: string) {
    const view = current.current;
    if (!view?.question || !view.gameId || pending.current === view.question.id) return;
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = (bytes[6] & 15) | 64; bytes[8] = (bytes[8] & 63) | 128;
    const hex = Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("");
    const submissionId = `${hex.slice(0,8)}-${hex.slice(8,12)}-${hex.slice(12,16)}-${hex.slice(16,20)}-${hex.slice(20)}`;
    if (command("answer", { gameId: view.gameId, questionId: view.question.id, optionId, submissionId })) {
      pending.current = view.question.id; setSelection({ question: view.question.id, option: optionId });
    }
  }
  return { guest, loaded, state, connection, error, setError, offset, command, answer, selectedOptionId: state?.question?.id === selection?.question ? selection?.option : null };
}
