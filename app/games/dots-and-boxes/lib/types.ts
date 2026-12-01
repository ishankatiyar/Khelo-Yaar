export type Phase = "WAITING_FOR_PLAYERS" | "READY" | "STARTING" | "IN_PROGRESS" | "PAUSED" | "COMPLETED" | "ABANDONED" | "CANCELLED";
export type Orientation = "HORIZONTAL" | "VERTICAL";
export interface Settings { rows: number; columns: number; turnSeconds: number }
export interface Player { id: string; name: string; avatar: string; seat: number; connected: boolean; ready: boolean; left: boolean; score: number; moves: number; doubleBoxes: number; bestStreak: number; timeouts: number }
export interface Edge { orientation: Orientation; row: number; column: number }
export interface LastMove extends Edge { playerId: string; clientMoveId: string; boxes: { row: number; column: number }[]; extraTurn: boolean }
export interface Snapshot {
  gameType: "DOTS_AND_BOXES"; roomCode: string; gameId: string | null; version: number; serverTime: string; status: Phase;
  hostId: string | null; settings: Settings; players: Player[]; horizontalEdges: number[][] | null; verticalEdges: number[][] | null;
  boxOwners: number[][] | null; currentPlayerId: string | null; moveCount: number; totalBoxes: number; claimedBoxes: number;
  deadline: string | null; reconnectDeadline: string | null; startedAt: string | null; completedAt: string | null; durationSeconds: number;
  winnerId: string | null; completionReason: string | null; lastMove: LastMove | null; rematchVotes: string[]; resultsSaved: boolean;
}
export interface Guest { token: string; playerId: string; expiresAt: string; roomCode: string }
export interface Registration { token: string; playerId: string; expiresAt: string; state: Snapshot }
export interface GameEvent { type: string; roomCode: string; gameId: string | null; version: number; timestamp: string; state: Snapshot | null; data: { clientMoveId?: string; code?: string; message?: string } | null }
export const avatars = ["lotus", "flute", "diya", "feather", "sun", "temple"];
export const terminal = (phase: Phase) => ["COMPLETED", "ABANDONED", "CANCELLED"].includes(phase);
