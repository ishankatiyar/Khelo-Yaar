import type { GameView } from "../../bhajan-battle/lib/types";
export type AvatarId="bolt"|"spark"|"flame"|"comet"|"circuit"|"medal";
export const avatarIds:AvatarId[]=["bolt","spark","flame","comet","circuit","medal"];
export type Difficulty="EASY"|"MEDIUM"|"HARD"|"MIXED";
export const categories={GENERAL_KNOWLEDGE:"General Knowledge",BOLLYWOOD:"Bollywood",QUICK_MATHS:"Quick Maths",CRICKET_AND_SPORTS:"Cricket & Sports",TRICK_QUESTIONS:"Trick Questions",LOGICAL_REASONING:"Logical Reasoning",INCREDIBLE_INDIA:"Incredible India",SCIENCE_AND_TECHNOLOGY:"Science & Technology",GUESS_THE_EMOJI:"Guess the Emoji",GEOGRAPHY:"Geography",BHAKTI_AND_SCRIPTURES:"Bhakti & Scriptures",ANIMALS_AND_NATURE:"Animals & Nature",TECHNOLOGY_AND_PROGRAMMING:"Tech & Programming",FOOD_AND_CULTURE:"Food & Culture",HISTORY:"History"};
export type Category=keyof typeof categories;
export interface RapidFireSettings {difficulty:Difficulty;categories:Category[];questionsPerRound:number;questionSeconds:number;maxPlayers:number}
export interface Stats {incorrectAnswers:number;acceptedSubmissions:number;questionsClosedWithoutSubmission:number;averageResponseMs:number;longestStreak:number;roundScores:number[]}
export interface RapidFireView extends GameView {gameType:"RAPID_FIRE";rapidFireSettings:RapidFireSettings;statistics:Record<string,Stats>;durationSeconds:number}
export const defaults:RapidFireSettings={difficulty:"MIXED",categories:Object.keys(categories) as Category[],questionsPerRound:10,questionSeconds:10,maxPlayers:20};
