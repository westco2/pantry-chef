package dev.seomyeongin.pantry.household;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

@Entity
@Table(name = "household_member")
@IdClass(HouseholdMember.Key.class)
public class HouseholdMember {

    public enum Role { OWNER, MEMBER }

    public record Key(Long householdId, Long userId) implements Serializable {
        public Key() { this(null, null); }
    }

    @Id
    @Column(name = "household_id")
    private Long householdId;

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    protected HouseholdMember() {}

    public HouseholdMember(Long householdId, Long userId, Role role, Instant joinedAt) {
        this.householdId = householdId;
        this.userId = userId;
        this.role = role;
        this.joinedAt = joinedAt;
    }

    public Long getHouseholdId() { return householdId; }
    public Long getUserId() { return userId; }
    public Role getRole() { return role; }
}
