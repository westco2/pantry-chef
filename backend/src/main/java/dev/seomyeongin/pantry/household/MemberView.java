package dev.seomyeongin.pantry.household;

/** 가구 구성원 표시용. JPQL 생성자 표현식에서 쓰므로 최상위 record로 둔다. */
public record MemberView(Long userId, String displayName, HouseholdMember.Role role) {}
