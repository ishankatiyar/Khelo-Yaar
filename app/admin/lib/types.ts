/** Response shapes of the admin API (only the fields the UI reads). */
export type Page<T> = { items: T[]; page: number; size: number; total: number };
export type KpiValue = { value: number | string; previous?: number | null; change?: number | null; currency?: string; note?: string };
export type DayRow = Record<string, string | number | null> & { date: string };
export type LiveGame = { rooms: number; lobbyRooms: number; playingRooms: number; onlinePlayers: number };
export type Live = { at: string; onlinePlayers: number; websocketConnections: number; activeRooms: number; lobbyRooms: number; playingRooms: number; finishedRooms: number; perGame: Record<string, LiveGame> };
export type Outcomes = { started: number; completed: number; cancelled: number; abandoned: number; inProgressOrUnknown: number; completionRate: number | null; abandonmentRate: number | null };
export type Overview = {
  range: { from: string; to: string; timezone: string }; instrumentedSince: string | null;
  dailyActive: DayRow[]; matches: DayRow[]; roomsCreated: DayRow[]; peakConcurrent: DayRow[]; newVsReturning: DayRow[];
  popularGames: { game: string; gameType: string; started: number | null; completed: number }[]; startedCountsCoverWholeRange: boolean;
  completionDistribution: Outcomes; hourly: { available: boolean; hasData: boolean; definition: string; byHour: { hour: number; events: number }[]; heatmap: { day: string; hour: number; events: number }[] };
};
export type RoomSummary = { roomCode: string; roomId: string; gameType: string; gameName: string; phase: string; status: string; hostName: string | null; connectedPlayers: number; members: number; capacity: number; createdAt: string | null; lastActivity: string | null; matchId: string | null; matchStartedAt: string | null; matchDurationSeconds: number | null; progress: string | null };
export type MatchRow = { matchId: string; gameType: string; roomCode: string; participants: number; winners: string[]; startedAt: string; completedAt: string | null; durationSeconds: number | null; status: string; completionReason: string | null };
export type Report = { id: string; type: string; description: string; reporterGuestId: string | null; relatedPlayerId: string | null; relatedGuestId: string | null; relatedPlayerName: string | null; relatedRoomCode: string | null; relatedMatchId: string | null; relatedQuestionId: string | null; relatedGameType: string | null; status: string; priority: string; adminNotes: string | null; createdAt: string; updatedAt: string; resolvedAt: string | null };
export type AuditEntry = { id: string; occurredAt: string; action: string; actor: string; targetType: string | null; targetId: string | null; result: string; reason: string | null; previousValues: unknown; updatedValues: unknown; correlationId: string | null };
export type ErrorGroup = { fingerprint: string; severity: string; category: string; component: string; message: string; correlationId: string | null; gameType: string | null; roomCode: string | null; firstSeen: string; lastSeen: string; occurrences: number };
export type SystemSummary = { status: string; database: boolean; uptimeSeconds: number; heapUsedRatio: number | null; recentErrors: number; serverErrorRate: number | null; p95Ms: number | null };
export type Dashboard = {
  generatedAt: string; timezone: string; comparisonBasis: string; live: Live; kpis: Record<string, KpiValue>; charts: Overview;
  recentMatches: MatchRow[]; recentRooms: RoomSummary[]; recentReports: Report[]; reportCounts: Record<string, number>; recentAdminActions: AuditEntry[]; system: SystemSummary; recentErrors: ErrorGroup[];
};
