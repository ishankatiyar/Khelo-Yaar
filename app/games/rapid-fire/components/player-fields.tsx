"use client";
import { avatarIds, type AvatarId } from "../lib/types";
import { Avatar } from "./rapid-fire-avatars";
export function PlayerFields({name,avatar,onName,onAvatar}:{name:string;avatar:AvatarId;onName:(v:string)=>void;onAvatar:(v:AvatarId)=>void}){
  return <><label>YOUR NAME<input name="nickname" autoComplete="nickname" maxLength={24} placeholder="Your game-night name" value={name} onChange={e=>onName(e.target.value)} required/></label><fieldset><legend>CHOOSE YOUR PLAYER</legend><div className="rf-avatar-picker">{avatarIds.map(id=><button type="button" key={id} aria-label={`${id} avatar`} aria-pressed={avatar===id} onClick={()=>onAvatar(id)}><Avatar kind={id} size={30}/></button>)}</div></fieldset></>;
}
