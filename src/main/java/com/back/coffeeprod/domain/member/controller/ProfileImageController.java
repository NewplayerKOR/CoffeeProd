package com.back.coffeeprod.domain.member.controller;

import com.back.coffeeprod.domain.member.service.ProfileImages;
import com.back.coffeeprod.global.common.CommonResponse;
import com.back.coffeeprod.global.security.auth.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/members/me/profile-image")
@RequiredArgsConstructor
public class ProfileImageController {
    private final ProfileImages images;

    @GetMapping
    public ResponseEntity<byte[]> read(@AuthenticationPrincipal CustomUserDetails user,
                                       jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate()).contentType(MediaType.IMAGE_JPEG)
                .body(images.read(user.getMember().getId()));
    }

    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CommonResponse<Map<String, Boolean>> replace(@AuthenticationPrincipal CustomUserDetails user,
                                                        @RequestPart("file") MultipartFile file) {
        images.replace(user.getMember().getId(), file);
        return CommonResponse.success(Map.of("hasProfileImage", true));
    }

    @DeleteMapping
    public CommonResponse<Map<String, Boolean>> delete(@AuthenticationPrincipal CustomUserDetails user) {
        images.delete(user.getMember().getId());
        return CommonResponse.success(Map.of("hasProfileImage", false));
    }
}
