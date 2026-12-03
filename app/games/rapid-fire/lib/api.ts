import { request as quizRequest, saveGuest as saveQuizGuest } from "../../bhajan-battle/lib/api";
import type { Registration } from "../../bhajan-battle/lib/types";
export function request<T>(path:string,method="GET",body?:unknown,token?:string){return quizRequest<T>(path,method,body,token,"rapid-fire");}
export function saveGuest(registration:Registration){return saveQuizGuest(registration,"rapidfire");}
