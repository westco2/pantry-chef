package dev.seomyeongin.pantry.auth;

import dev.seomyeongin.pantry.auth.AuthDtos.HouseholdRef;
import dev.seomyeongin.pantry.auth.AuthDtos.LoginRequest;
import dev.seomyeongin.pantry.auth.AuthDtos.MeResponse;
import dev.seomyeongin.pantry.auth.AuthDtos.SignupRequest;
import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.household.HouseholdService;
import dev.seomyeongin.pantry.user.AppUser;
import dev.seomyeongin.pantry.user.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Clock;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository contextRepository;
    private final HouseholdService households;
    private final Clock clock;

    public AuthController(AppUserRepository users, PasswordEncoder passwordEncoder,
                          AuthenticationManager authenticationManager, SecurityContextRepository contextRepository,
                          HouseholdService households, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.contextRepository = contextRepository;
        this.households = households;
        this.clock = clock;
    }

    /** 앱이 처음 뜰 때 호출해 XSRF-TOKEN 쿠키를 받는다. */
    @GetMapping("/csrf")
    Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName());
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    MeResponse signup(@Valid @RequestBody SignupRequest req) {
        String email = Emails.normalize(req.email());
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("EMAIL_TAKEN", "이미 가입한 이메일이에요");
        }
        AppUser user = users.save(new AppUser(email, passwordEncoder.encode(req.password()),
                req.displayName().trim(), clock.instant()));
        return new MeResponse(user.getId(), user.getEmail(), user.getDisplayName(), null);
    }

    @PostMapping("/login")
    MeResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        Authentication auth = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(Emails.normalize(req.email()), req.password()));
        // 세션 고정 공격 방지: 로그인 전 세션 ID를 그대로 쓰지 않는다.
        request.getSession(true);
        request.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        return me((AppUserPrincipal) auth.getPrincipal());
    }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal AppUserPrincipal principal) {
        AppUser user = users.findById(principal.id())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNKNOWN_USER", "다시 로그인해 주세요"));
        HouseholdRef household = households.findMembership(user.getId())
                .map(h -> new HouseholdRef(h.getId(), h.getName()))
                .orElse(null);
        return new MeResponse(user.getId(), user.getEmail(), user.getDisplayName(), household);
    }
}
