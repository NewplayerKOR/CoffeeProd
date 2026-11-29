# Phase 03 백엔드 API 인계

대상 작업은 `DEV-BE-SIGNUP-EMAIL-001`, `DEV-BE-PROFILE-IMAGE-001`, `DEV-BE-REVIEW-IMAGE-001`이다. JSON API는 기존 `CommonResponse`의 `status`, `message`, `data`, `errors` 형식을 사용한다. 사진 본문은 이미지 바이너리다.

## 가입 이메일 인증

| API | 요청 | 성공 응답 |
| --- | --- | --- |
| `POST /api/v1/auth/signup/email/send` | `email`, 재발송 시 `transactionId` | 200, `data.transactionId` |
| `POST /api/v1/auth/signup/email/verify` | `email`, `transactionId`, 6자리 문자열 `code` | 200, `data.available`와 가입 가능한 경우에만 `data.grant` |
| `POST /api/v1/auth/signup` | 기존 `email`, `password`, `name`, `nickname` 및 `transactionId`, `grant` | 200, 회원 정보 |
| `GET /api/v1/auth/check-email` | 종료 안내 | 410, 가입 이메일 인증 안내 |

- 이메일 주소 변경 시 거래와 권한을 초기화한다. 발송·확인의 응답은 `Cache-Control: no-store`다. 인증 코드와 가입 권한은 각각 5분간 유효하다. 동일 거래 재발송은 60초 뒤 진행하며, 발송 성공 시 코드를 교체한다.
- 이메일이 이미 사용 중이면 유효한 코드를 입력한 뒤 `available: false`를 반환한다. 화면에서 로그인과 비밀번호 복구 경로를 안내한다. 잘못된 또는 만료·소비된 인증은 400, 한도 초과는 429, 발송·Redis 장애는 503이다. 정상 인증 후 경쟁으로 같은 이메일이나 닉네임이 등록되면 최종 가입은 409다. 최종 가입 요청에서 인증 권한이 소비된 경우에는 새 코드를 요청한다.
- 운영 전환 전에 운영 DB의 `lower(btrim(email))`별 중복 건수를 점검한다. 충돌을 해결한 뒤 백엔드 이미지와 새 가입 프런트를 같은 작업 창에 적용한다. V22가 기존 주소의 공백과 대소문자를 정규화한다. 이행 후 기존 로컬 로그인·OAuth 가입 및 계정 연결·비밀번호 복구를 확인한다.

## 프로필 사진

- `GET /api/v1/members/me`의 `data.hasProfileImage`로 사용자 사진 유무를 확인한다.
- `/api/v1/members/me/profile-image`의 GET·PUT·DELETE는 본인 Bearer 토큰을 요구한다. GET은 JPEG와 `Cache-Control: private, no-store`를 반환하며 사진이 없으면 404다. PUT은 하나의 multipart `file`을 받아 200과 `data.hasProfileImage: true`를 반환한다. DELETE는 반복해도 200과 `data.hasProfileImage: false`를 반환한다.
- 브라우저는 인증 헤더가 있는 요청으로 파일을 받을 수 있다. 로그아웃·계정 변경·화면 이탈 시 이전 파일과 객체 URL을 해제한다.

## 리뷰 사진

- `POST /api/v1/products/{productId}/reviews`는 기존 JSON 작성과 multipart 작성을 지원한다. Multipart의 `review`는 `Content-Type: application/json`인 `{"rating":5,"content":"리뷰 본문"}` 파트다. 새 사진은 `images` 이름으로 반복해 첨부한다. HTTP 상태는 기존 201이다.
- `PUT /api/v1/reviews/{reviewId}`의 기존 JSON은 현재 사진을 유지한다. Multipart의 `review`에 `rating`, `content`와 선택적인 `removedImageIds`를 보낸다. 목록에 없는 사진은 순서를 유지하고 새 사진을 뒤에 추가한다. 현재 리뷰에 속하지 않은 삭제 ID나 최종 3장 초과는 400이다.
- 목록·작성·수정 응답의 `images`는 `{"id":123,"url":"/api/v1/reviews/45/images/123"}` 배열이다. 사진이 없으면 `[]`를 반환한다. 비회원도 공개 상품의 현재 첨부를 조회할 수 있다. GET은 `image/jpeg`와 `Cache-Control: no-store`를 반환한다. 사진 제거·리뷰 삭제·회원 탈퇴·상품 숨김 뒤 404를 반환한다. 탈퇴 후 본문과 별점은 유지한다.

## 이미지 설정과 정리

- 실제 JPEG·PNG 파일만 받는다. 파일당 5 MiB, 원본 가로·세로 각각 4,096px까지 허용한다. 프로필은 중앙을 잘라 512×512 JPEG, 리뷰는 비율을 유지해 긴 변 최대 1,280px JPEG로 저장한다. 프로필과 리뷰 모두 투명 영역을 흰색으로 합성하고 변환본을 저장한다.
- 잘못된 파일·치수·파트는 400, 파일 또는 요청 크기 초과는 413, 잘못된 `Content-Type`은 415, 저장소 장애는 503이다. 인증 실패는 401, 권한·구매 자격 실패는 403이다. 저장소 장애 시 기존 사진과 리뷰를 유지한다.
- `R2_IMAGE_ENDPOINT`에 Cloudflare S3 호환 HTTPS 엔드포인트를 입력한다. 프로필 및 리뷰에 각각 `R2_PROFILE_IMAGE_*`, `R2_REVIEW_IMAGE_*`의 `BUCKET`, `ACCESS_KEY_ID`, `SECRET_ACCESS_KEY`를 전달한다. 버킷 두 곳은 각각 비공개 상태로 두고, 각 자격 증명은 해당 버킷의 Object Read & Write로 제한한다. 운영 변수는 비밀 설정으로 주입한다. [Cloudflare R2 S3 연동](https://developers.cloudflare.com/r2/get-started/s3/)
- 객체 삭제는 참조 정리가 커밋된 뒤 예약을 처리한다. 준비 상태로 남은 업로드는 30분 뒤, 삭제 실패는 5분 뒤 정리 후보가 된다. 정리 작업은 각 버킷의 이 기능 전용 접두사에서 24시간 이상 된 미기록 키도 대조한다. 복구 후 DB의 현재 참조와 R2 객체가 일치하는지 점검한다.

실제 Resend 수신, Cloudflare R2 및 운영 검증은 프런트 작업 완료 후 별도 QA로 진행한다.
