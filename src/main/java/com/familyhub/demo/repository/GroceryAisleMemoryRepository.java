package com.familyhub.demo.repository;

import com.familyhub.demo.model.GroceryAisleMemory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/** A family's remembered grocery aisles. */
public interface GroceryAisleMemoryRepository extends JpaRepository<GroceryAisleMemory, GroceryAisleMemory.Key> {

    /** Everything a family has filed by hand. */
    @Query("select m from GroceryAisleMemory m where m.id.familyId = :familyId")
    List<GroceryAisleMemory> findByFamilyId(@Param("familyId") UUID familyId);
}
