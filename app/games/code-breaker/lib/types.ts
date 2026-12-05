export type Settings={difficulty:"EASY"|"CLASSIC"|"HARD"|"EXPERT";turnSeconds:number;maxTurns:number;selectionMode:"MANUAL"|"RANDOM"};
export const defaults:Settings={difficulty:"CLASSIC",turnSeconds:30,maxTurns:15,selectionMode:"MANUAL"};
export type Guest={token:string;playerId:string;roomCode:string;expiresAt:string};
export type Guess={id:string;turn:number;code:string|null;exact:number;misplaced:number;status:"ACCEPTED"|"TIMEOUT";submittedAt:string;responseMillis:number};
export type Player={id:string;name:string;avatar:import("../../maths-mayhem/lib/types").AvatarId;connected:boolean;ready:boolean;left:boolean;codeReady:boolean;turns:number;guesses:number;bestExact:number;averageResponseSeconds:number};
export type View={roomCode:string;roomId:string;gameId:string|null;version:number;serverTime:string;status:string;settings:Settings;codeLength:number;hostId:string|null;starterId:string|null;currentPlayerId:string|null;turnId:string|null;deadline:string|null;reconnectDeadline:string|null;players:Player[];ownCode:string|null;generatedCode:boolean;history:Guess[];revealedCodes:Record<string,string>;finalHistories:Record<string,Guess[]>;winnerId:string|null;completionReason:string|null;startedAt:string|null;completedAt:string|null;durationSeconds:number;resultsSaved:boolean;rematchVotes:string[]};
export type Registration=Omit<Guest,"roomCode">&{state:View};
export type Event={type:string;roomCode:string;version:number;state?:View;data?:{message?:string;code?:string;submissionId?:string}};
