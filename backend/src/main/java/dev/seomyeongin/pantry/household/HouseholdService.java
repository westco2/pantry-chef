package dev.seomyeongin.pantry.household;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.household.HouseholdDtos.HouseholdResponse;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HouseholdService {

    /** 헷갈리는 글자(0 O 1 I L)를 뺀 초대 코드 문자. */
    private static final char[] CODE_CHARS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();
    private static final int CODE_LENGTH = 8;

    private final HouseholdRepository households;
    private final HouseholdMemberRepository members;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public HouseholdService(HouseholdRepository households, HouseholdMemberRepository members, Clock clock) {
        this.households = households;
        this.members = members;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<Household> findMembership(Long userId) {
        return members.findByUserId(userId).flatMap(m -> households.findById(m.getHouseholdId()));
    }

    /** 냉장고 API의 시작점. 가구가 없으면 쓸 수 있는 데이터가 없다. */
    @Transactional(readOnly = true)
    public Long requireHouseholdId(Long userId) {
        return members.findByUserId(userId)
                .map(HouseholdMember::getHouseholdId)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "HOUSEHOLD_REQUIRED",
                        "먼저 가구를 만들거나 초대 코드로 참여해 주세요"));
    }

    @Transactional
    public HouseholdResponse create(Long userId, String name) {
        ensureNotMember(userId);
        Household household = households.save(new Household(name.trim(), newInviteCode(), clock.instant()));
        members.save(new HouseholdMember(household.getId(), userId, HouseholdMember.Role.OWNER, clock.instant()));
        return view(household);
    }

    @Transactional
    public HouseholdResponse join(Long userId, String inviteCode) {
        ensureNotMember(userId);
        Household household = households.findByInviteCode(inviteCode.trim().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.notFound("INVITE_NOT_FOUND", "초대 코드를 찾을 수 없어요"));
        members.save(new HouseholdMember(household.getId(), userId, HouseholdMember.Role.MEMBER, clock.instant()));
        return view(household);
    }

    @Transactional(readOnly = true)
    public HouseholdResponse mine(Long userId) {
        Long householdId = requireHouseholdId(userId);
        return view(households.findById(householdId).orElseThrow());
    }

    private HouseholdResponse view(Household h) {
        return new HouseholdResponse(h.getId(), h.getName(), h.getInviteCode(), members.findMemberViews(h.getId()));
    }

    private void ensureNotMember(Long userId) {
        if (members.findByUserId(userId).isPresent()) {
            throw ApiException.conflict("ALREADY_IN_HOUSEHOLD", "이미 가구에 속해 있어요");
        }
    }

    private String newInviteCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) {
                sb.append(CODE_CHARS[random.nextInt(CODE_CHARS.length)]);
            }
            String code = sb.toString();
            if (households.findByInviteCode(code).isEmpty()) return code;
        }
        throw new IllegalStateException("초대 코드 생성 실패");
    }
}
