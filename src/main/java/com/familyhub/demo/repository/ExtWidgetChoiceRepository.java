package com.familyhub.demo.repository;

import com.familyhub.demo.model.ExtWidgetChoice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Parents' show/hide choices for Home strip tiles. */
public interface ExtWidgetChoiceRepository extends JpaRepository<ExtWidgetChoice, UUID> {
    List<ExtWidgetChoice> findByFamilyId(UUID familyId);

    Optional<ExtWidgetChoice> findByFamilyIdAndSourceAndWidgetKey(UUID familyId, String source, String widgetKey);
}
