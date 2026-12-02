"use client";
import { useQuizRoom } from "../../shared/use-quiz-room";
import type { GameView } from "./types";
export function useRoom(code:string){return useQuizRoom<GameView>(code,"bhajan-battle","bhajan");}