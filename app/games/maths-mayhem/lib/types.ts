import type { GameView } from "../../bhajan-battle/lib/types";
export type AvatarId="pi"|"compass"|"abacus"|"calculator"|"ruler"|"cube";
export const avatarIds:AvatarId[]=["pi","compass","abacus","calculator","ruler","cube"];
export type Difficulty="EASY"|"MEDIUM"|"HARD"|"MIXED";
export const categories={ADDITION:"Addition",SUBTRACTION:"Subtraction",MULTIPLICATION:"Multiplication",DIVISION:"Division",BODMAS:"BODMAS",PERCENTAGE:"Percentages",SQUARE:"Squares",SQUARE_ROOT:"Square roots",CUBE:"Cubes",CUBE_ROOT:"Cube roots",FRACTION:"Fractions",ALGEBRA:"Algebra",NUMBER_SEQUENCE:"Sequences",HCF:"HCF",LCM:"LCM",MISSING_NUMBER:"Missing numbers"};
export type Category=keyof typeof categories;
export interface MathsSettings {difficulty:Difficulty;categories:Category[];questionsPerRound:number;questionSeconds:number;maxPlayers:number}
export interface Stats {incorrectAnswers:number;acceptedSubmissions:number;questionsClosedWithoutSubmission:number;averageResponseMs:number;longestStreak:number;roundScores:number[]}
export interface MathsView extends GameView {gameType:"MATHS_MAYHEM";mathsSettings:MathsSettings;statistics:Record<string,Stats>;durationSeconds:number}
export const defaults:MathsSettings={difficulty:"MIXED",categories:Object.keys(categories) as Category[],questionsPerRound:10,questionSeconds:15,maxPlayers:20};
