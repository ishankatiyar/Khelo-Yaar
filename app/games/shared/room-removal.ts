export const removedMessage="You have been removed from the room by the host.";
export function notifyRoom(message:string,path?:string){sessionStorage.setItem("khelo:room-notice",JSON.stringify({message,path}));window.dispatchEvent(new Event("khelo-room-notice"));}

/** Shared by every room transport. The caller disposes only the room's subscriptions/actions. */
export function roomRemoval({code,game,namespace,dispose}:{code:string;game:string;namespace:string;dispose:()=>void}){
  let removed=false;
  // The server-authored message distinguishes host removal, moderator removal and room closure.
  function remove(message=removedMessage){if(removed)return;removed=true;dispose();sessionStorage.removeItem(`${namespace}:${code}`);const path=`/games/${game}`;notifyRoom(message,path);window.location.replace(path);}
  return {
    event(event:{type?:string;roomCode?:string;data?:{message?:unknown}|null}){if(event.type!=="REMOVED_FROM_ROOM"||event.roomCode!==code)return false;remove(typeof event.data?.message==="string"&&event.data.message.length<200?event.data.message:removedMessage);return true;},
    error(error:unknown){if(!error||typeof error!=="object"||!("code" in error))return false;if(error.code==="ROOM_REMOVED"){remove();return true;}if(error.code==="PLAYER_BANNED"){remove("This guest profile is temporarily restricted from Khelo Yaar games.");return true;}return false;},
  };
}
