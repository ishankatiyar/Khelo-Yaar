export const removedMessage="You have been removed from the room by the host.";
export function notifyRoom(message:string,path?:string){sessionStorage.setItem("khelo:room-notice",JSON.stringify({message,path}));window.dispatchEvent(new Event("khelo-room-notice"));}

/** Shared by every room transport. The caller disposes only the room's subscriptions/actions. */
export function roomRemoval({code,game,namespace,dispose}:{code:string;game:string;namespace:string;dispose:()=>void}){
  let removed=false;
  function remove(){if(removed)return;removed=true;dispose();sessionStorage.removeItem(`${namespace}:${code}`);const path=`/games/${game}`;notifyRoom(removedMessage,path);window.location.replace(path);}
  return {
    event(event:{type?:string;roomCode?:string}){if(event.type!=="REMOVED_FROM_ROOM"||event.roomCode!==code)return false;remove();return true;},
    error(error:unknown){if(!error||typeof error!=="object"||!("code" in error)||error.code!=="ROOM_REMOVED")return false;remove();return true;},
  };
}
