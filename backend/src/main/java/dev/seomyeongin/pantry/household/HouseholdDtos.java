package dev.seomyeongin.pantry.household;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class HouseholdDtos {
    private HouseholdDtos() {}

    public record CreateRequest(@NotBlank @Size(max = 50) String name) {}

    public record JoinRequest(@NotBlank String inviteCode) {}


    public record HouseholdResponse(Long id, String name, String inviteCode, List<MemberView> members) {}
}
