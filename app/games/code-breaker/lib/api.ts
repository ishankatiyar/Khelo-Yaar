import {request as gameRequest} from "../../bhajan-battle/lib/api";
import type {Guest,Registration} from "./types";
export {socketUrl,ApiError} from "../../shared/platform-api";
export function request<T>(path:string,method="GET",body?:unknown,token?:string){return gameRequest<T>(path,method,body,token,"code-breaker");}
export function saveGuest(r:Registration){const g:Guest={token:r.token,playerId:r.playerId,expiresAt:r.expiresAt,roomCode:r.state.roomCode};sessionStorage.setItem(`code:${g.roomCode}`,JSON.stringify(g));window.dispatchEvent(new Event("code-session"));return g;}
export function loadGuest(code:string):Guest|null{try{const g=JSON.parse(sessionStorage.getItem(`code:${code}`)||"null") as Guest|null;return g?.roomCode===code&&Date.parse(g.expiresAt)>Date.now()?g:null;}catch{return null;}}
