package showroomz.api.seller.image.controller;

import org.springframework.security.core.context.SecurityContextHolder;
import showroomz.api.seller.auth.service.SellerImageUploadAuthorization;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import showroomz.api.app.image.DTO.ImageUploadResponse;
import showroomz.api.app.image.service.ImageService;
import showroomz.api.app.image.type.ImageType;
import showroomz.api.seller.image.docs.AdminImageControllerDocs;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

@RestController
@RequestMapping("/v1/seller/images")
@RequiredArgsConstructor
public class SellerImageController implements AdminImageControllerDocs {

    private final ImageService imageService;

    @Override
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImageUploadResponse> uploadMarketImage(
            @RequestParam("type") String typeParam,
            @RequestParam("file") MultipartFile file) {

        // 1. 이미지 타입 검증
        ImageType imageType;
        try {
            imageType = ImageType.valueOf(typeParam.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_IMAGE_TYPE);
        }

        if (!ImageType.SELLER_ALLOWED_TYPES.contains(imageType)) {
            throw new BusinessException(ErrorCode.INVALID_IMAGE_TYPE);
        }
        // 온보딩 registerToken(1226 AK-20)은 브랜드 프로필 이미지만 올릴 수 있다.
        if (imageType != ImageType.MARKET
                && !SellerImageUploadAuthorization.hasRole(SecurityContextHolder.getContext().getAuthentication())) {
            throw new BusinessException(ErrorCode.INVALID_IMAGE_TYPE);
        }

        // 2. 업로드 (Service는 기존 로직 재사용)
        ImageUploadResponse response = imageService.uploadImage(file, imageType);
        return ResponseEntity.ok(response);
    }
}

