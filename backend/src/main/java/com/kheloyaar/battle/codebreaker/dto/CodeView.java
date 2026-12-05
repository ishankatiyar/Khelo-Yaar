package com.kheloyaar.battle.codebreaker.dto;
import com.kheloyaar.battle.codebreaker.model.*;
import java.time.*;
import java.util.*;
/** A null viewer produces a PUBLIC snapshot, safe for room topics and moderation. */
public record CodeView(String roomCode,UUID roomId,UUID gameId,long version,Instant serverTime,String status,CodeSettings settings,int codeLength,
    UUID hostId,UUID starterId,UUID currentPlayerId,UUID turnId,Instant deadline,Instant reconnectDeadline,List<Member> players,
    String ownCode,boolean generatedCode,List<CodeRoom.Guess> history,Map<UUID,String> revealedCodes,Map<UUID,List<CodeRoom.Guess>> finalHistories,
    UUID winnerId,String completionReason,Instant startedAt,Instant completedAt,long durationSeconds,boolean resultsSaved,Set<UUID> rematchVotes){
    public record Member(UUID id,String name,String avatar,boolean connected,boolean ready,boolean left,boolean codeReady,int turns,int guesses,int bestExact,double averageResponseSeconds){}
    public static CodeView of(CodeRoom r,UUID viewer,Instant now){
        var m=r.match;boolean participant=m!=null&&viewer!=null&&m.players.contains(viewer),reveal=participant&&r.phase.terminal();
        var members=r.players.values().stream().map(p->{var h=m==null?List.<CodeRoom.Guess>of():m.history.getOrDefault(p.id,List.of());var valid=h.stream().filter(g->g.status().equals("ACCEPTED")).toList();return new Member(p.id,p.name,p.avatar,p.connected(),p.ready,p.left,m!=null&&m.secrets.containsKey(p.id),h.size(),valid.size(),valid.stream().mapToInt(CodeRoom.Guess::exact).max().orElse(0),valid.stream().mapToLong(CodeRoom.Guess::responseMillis).average().orElse(0)/1000);}).toList();
        Map<UUID,List<CodeRoom.Guess>> histories=new LinkedHashMap<>();if(reveal)m.history.forEach((id,h)->histories.put(id,List.copyOf(h)));
        return new CodeView(r.code,r.access.roomId,m==null?null:m.id,r.version,now,r.phase.name(),r.settings,r.settings.codeLength(),r.hostId,m==null?null:m.starter,m==null?null:m.active,m==null?null:m.turnId,r.deadline,r.pauseEnds.values().stream().min(Comparator.naturalOrder()).orElse(null),members,
            participant?m.secrets.get(viewer):null,participant&&m.generated.contains(viewer),participant?List.copyOf(m.history.get(viewer)):List.of(),reveal?Map.copyOf(m.secrets):Map.of(),histories,m==null?null:m.winner,m==null?null:m.reason,m==null?null:m.startedAt,m==null?null:m.completedAt,m==null?0:Duration.between(m.startedAt,m.completedAt==null?now:m.completedAt).toSeconds(),m!=null&&m.saved,Set.copyOf(r.rematchVotes));
    }
}
