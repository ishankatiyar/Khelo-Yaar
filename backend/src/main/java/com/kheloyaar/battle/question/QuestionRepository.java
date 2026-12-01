package com.kheloyaar.battle.question;

import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface QuestionRepository extends JpaRepository<QuestionEntity, UUID> {
    @Query("select distinct q from QuestionEntity q join fetch q.options where q.active = true")
    List<QuestionEntity> findActive();
}
