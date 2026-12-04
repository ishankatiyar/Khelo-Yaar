export type Phase = "WAITING_FOR_PLAYERS" | "READY" | "STARTING" | "IN_PROGRESS" | "PAUSED" | "COMPLETED" | "ABANDONED" | "CANCELLED";
export interface Settings { turnSeconds: number }
export interface Player { id: string; name: string; avatar: string; seat: number; connected: boolean; ready: boolean; left: boolean; microBoardsWon: number; moves: number; timeouts: number }
export interface Move { microBoard: number; cell: number }
export interface LastMove extends Move { playerId: string; clientMoveId: string; microResult: number; macroWin: boolean }
export interface Snapshot {
  gameType: "ULTIMATE_TIC_TAC_TOE"; roomCode: string; gameId: string | null; version: number; serverTime: string; status: Phase;
  hostId: string | null; settings: Settings; players: Player[]; cells: number[][] | null; microStatus: number[] | null;
  forcedBoard: number | null; currentPlayerId: string | null; moveCount: number;
  deadline: string | null; reconnectDeadline: string | null; startedAt: string | null; completedAt: string | null; durationSeconds: number;
  winnerId: string | null; completionReason: string | null; winningLine: number[] | null; lastMove: LastMove | null; rematchVotes: string[]; resultsSaved: boolean;
}
export interface Guest { token: string; playerId: string; expiresAt: string; roomCode: string }
export interface Registration { token: string; playerId: string; expiresAt: string; state: Snapshot }
export interface GameEvent { type: string; roomCode: string; gameId: string | null; version: number; timestamp: string; state: Snapshot | null; data: { clientMoveId?: string; code?: string; message?: string; microBoardWon?: boolean; microBoardDrawn?: boolean } | null }
export const avatars = ["lotus", "flute", "diya", "feather", "sun", "temple"];
export const terminal = (phase: Phase) => ["COMPLETED", "ABANDONED", "CANCELLED"].includes(phase);
/** microStatus values: 0 open, 1 won by seat 1, 2 won by seat 2, 3 drawn. */
export const OPEN = 0, WON_SEAT1 = 1, WON_SEAT2 = 2, DRAW = 3;
