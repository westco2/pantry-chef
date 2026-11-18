package dev.seomyeongin.pantry.household;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface HouseholdMemberRepository extends JpaRepository<HouseholdMember, HouseholdMember.Key> {

    Optional<HouseholdMember> findByUserId(Long userId);

    @Query("""
            select new dev.seomyeongin.pantry.household.MemberView(u.id, u.displayName, m.role)
            from HouseholdMember m join AppUser u on u.id = m.userId
            where m.householdId = :householdId
            order by m.joinedAt
            """)
    List<MemberView> findMemberViews(Long householdId);
}
