export type Phase = "WAITING_FOR_PLAYERS" | "STARTING" | "ROUND_IN_PROGRESS" | "QUESTION_ACTIVE" | "QUESTION_REVEAL" | "ROUND_TRANSITION" | "TIE_BREAK" | "GAME_COMPLETED" | "CANCELLED";
export type AvatarId = "lotus" | "flute" | "diya" | "feather" | "sun" | "temple";
export interface Settings { questionsPerRound: number; questionSeconds: number; maxPlayers: number; category: string }
export interface Category { id: string; name: string; available: number; maxQuestionsPerRound: number; enabled: boolean }
export interface Player { id: string; name: string; avatar: AvatarId; connected: boolean; ready: boolean; left: boolean; score: number; rank: number; correctAnswers: number; questionsWon: number }
export interface Question { id: string; text: string; category: string; difficulty: string; language: string; options: { id: string; text: string }[]; startedAt: string; deadline: string; correctOptionId: string | null; winnerId: string | null; explanation: string | null; sourceTitle: string | null; sourceAuthor: string | null; sourceReference: string | null; rightsStatus: string | null }
export interface GameView { roomCode: string; gameId: string | null; state: Phase; version: number; serverTime: string; hostId: string | null; settings: Settings; players: Player[]; round: number; questionNumber: number; deadline: string | null; question: Question | null; contenders: string[]; winners: string[]; resultsSaved: boolean }
export interface Guest { token: string; playerId: string; expiresAt: string; roomCode: string }
export interface Registration { token: string; playerId: string; expiresAt: string; state: GameView }
export interface GameEvent { type: string; roomCode?: string; gameId?: string; version?: number; timestamp: string; state?: GameView; data?: { code?: string; message?: string; questionId?: string; optionId?: string; submissionId?: string } }
export const avatarIds: AvatarId[] = ["lotus", "flute", "diya", "feather", "sun", "temple"];
export const categoryNames: Record<string, string> = { MIXED: "Mixed Bhakti", PRAANDHAN: "Praandhan", MANGALACHARAN: "Mangalacharan", NARAYAN_KAVACH: "Narayan Kavach" };
