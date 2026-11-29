package com.back.coffeeprod.domain.member.controller;

import com.back.coffeeprod.domain.member.service.MemberEmail;
import com.back.coffeeprod.domain.member.service.SignupEmailService;
import com.back.coffeeprod.global.common.CommonResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth/signup/email")
@RequiredArgsConstructor
public class SignupEmailController {
    public static final String TOKEN_FORMAT = "[A-Za-z0-9_-]{43}";
    private final SignupEmailService signup;

    public record Send(@NotBlank @Email @Size(max = 100) String email,
                       @Pattern(regexp = TOKEN_FORMAT) String transactionId) {
        public Send {
            email = MemberEmail.normalize(email);
        }
    }

    public record Verify(@NotBlank @Email @Size(max = 100) String email,
                         @NotNull @Pattern(regexp = TOKEN_FORMAT) String transactionId,
                         @NotNull @Pattern(regexp = "[0-9]{6}") String code) {
        public Verify {
            email = MemberEmail.normalize(email);
        }
    }

    @ModelAttribute
    void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @PostMapping("/send")
    public CommonResponse<Map<String, String>> send(@Valid @RequestBody Send request, HttpServletRequest servletRequest) {
        String id = signup.send(request.email(), request.transactionId(), servletRequest.getRemoteAddr());
        return CommonResponse.success(Map.of("transactionId", id));
    }

    @PostMapping("/verify")
    public CommonResponse<Map<String, Object>> verify(@Valid @RequestBody Verify request) {
        return CommonResponse.success(signup.verify(request.email(), request.transactionId(), request.code()));
    }
}
