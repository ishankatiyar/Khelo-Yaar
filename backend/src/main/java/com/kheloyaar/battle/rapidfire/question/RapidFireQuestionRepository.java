package com.kheloyaar.battle.rapidfire.question;

import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface RapidFireQuestionRepository extends JpaRepository<RapidFireQuestionEntity, UUID> {
    @Query("select distinct q from RapidFireQuestionEntity q join fetch q.options where q.active = true")
    List<RapidFireQuestionEntity> findActive();
}
