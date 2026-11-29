# Phase 03 백엔드 API 인계

2026-11-30 공개 사진 정책을 반영한 백엔드 계약이다. 대상 작업은 `DEV-BE-SIGNUP-EMAIL-001`, `DEV-BE-PROFILE-IMAGE-001`, `DEV-BE-REVIEW-IMAGE-001`이다. JSON API는 기존 `CommonResponse`의 `status`, `message`, `data`, `errors` 형식을 사용한다. 사진 본문은 이미지 바이너리다.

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
- 마이페이지는 인증 헤더가 있는 기존 조회 API로 파일을 받는다. 첨부된 프로필 사진은 공개 리뷰에 작성자 아바타로도 표시한다. 로그아웃·계정 변경·화면 이탈 시 이전 파일과 객체 URL을 해제한다.

## 리뷰 사진

- `POST /api/v1/products/{productId}/reviews`는 기존 JSON 작성과 multipart 작성을 지원한다. Multipart의 `review`는 `Content-Type: application/json`인 `{"rating":5,"content":"리뷰 본문"}` 파트다. 새 사진은 `images` 이름으로 반복해 첨부한다. HTTP 상태는 기존 201이다.
- `PUT /api/v1/reviews/{reviewId}`의 기존 JSON은 현재 사진을 유지한다. Multipart의 `review`에 `rating`, `content`와 선택적인 `removedImageIds`를 보낸다. 목록에 없는 사진은 순서를 유지하고 새 사진을 뒤에 추가한다. 현재 리뷰에 속하지 않은 삭제 ID나 최종 3장 초과는 400이다.
- 목록·작성·수정 응답의 `images`는 `{"id":123,"url":"https://aasets-coffeeprod.ttagyulab.com/phase03/review/<uuid>.jpg"}` 배열이다. 사진이 없으면 `[]`를 반환한다. 새 공개 URL은 별도 인증 헤더 없이 읽는다. 프런트는 기존 상대 API 경로도 처리한다.
- 같은 응답의 `authorAvatarUrl`은 현재 프로필 JPEG의 공개 URL이다. 사진이 없거나 작성자가 탈퇴했으면 `null`이며 화면에는 기본 아바타를 표시한다.
- 호환 조회 `GET /api/v1/reviews/{reviewId}/images/{imageId}`는 기존처럼 공개 상품의 현재 첨부만 제공한다. 상품을 숨기면 리뷰 목록과 이 조회 API는 404를 반환하고 CDN 직접 URL은 유지한다.
- 로컬·OAuth 탈퇴 후 리뷰 본문·별점·첨부는 계속 표시된다. 탈퇴한 작성자는 익명 이름과 기본 아바타로 표시한다. 이전에 받은 프로필·리뷰 사진의 직접 URL은 유지된다. 프런트 업로드 화면에는 비회원 공개와 탈퇴 후 기존 링크 유지 정책을 안내한다.

## 이미지 설정과 정리

- 실제 JPEG·PNG 파일만 받는다. 파일당 5 MiB, 원본 가로·세로 각각 4,096px까지 허용한다. 프로필은 중앙을 잘라 512×512 JPEG, 리뷰는 비율을 유지해 긴 변 최대 1,280px JPEG로 저장한다. 프로필과 리뷰 모두 투명 영역을 흰색으로 합성하고 변환본을 저장한다.
- 잘못된 파일·치수·파트는 400, 파일 또는 요청 크기 초과는 413, 잘못된 `Content-Type`은 415, 저장소 장애는 503이다. 인증 실패는 401, 권한·구매 자격 실패는 403이다. 저장소 장애 시 기존 사진과 리뷰를 유지한다.
- 공용 저장소에는 `R2_IMAGE_BUCKET=coffeeprod-img`와 `R2_IMAGE_PUBLIC_BASE_URL=https://aasets-coffeeprod.ttagyulab.com`을 사용한다. `R2_IMAGE_ENDPOINT`는 Cloudflare S3 엔드포인트다. `R2_IMAGE_ACCESS_KEY_ID`와 `R2_IMAGE_SECRET_ACCESS_KEY`는 해당 버킷의 Object Read & Write 자격 증명으로 서버에만 주입한다. 기존 프로필·리뷰 개별 버킷 변수는 공용 변수로 교체한다. [Cloudflare R2 S3 연동](https://developers.cloudflare.com/r2/get-started/s3/)
- 프로필은 `phase03/profile/`, 리뷰 사진은 `phase03/review/` 아래에만 저장하고 정리한다. 새 JPEG의 `Cache-Control`은 `no-store`다. Cloudflare에서 기존 공개 호스트의 두 접두사에만 Bypass cache를 적용하고 상품 이미지 캐시를 유지한다. 프런트에서도 이 URL에 별도 이미지 최적화 캐시를 적용하지 않는다. [Cloudflare Cache Rules](https://developers.cloudflare.com/cache/how-to/cache-rules/settings/)
- 프로필 교체·삭제, 리뷰 첨부 제거, 리뷰 자체 삭제로 참조가 사라지면 커밋 후 객체를 삭제한다. 정리 완료 후 이전 직접 URL은 404를 반환한다. 준비 상태로 남은 업로드는 30분 뒤, 실패한 삭제는 5분 뒤 다시 정리 후보가 된다. 정리 작업은 두 접두사에서 24시간 이상 된 미기록 이미지도 확인한다.
- 운영 적용 전에 공개 도메인 상태와 두 접두사 충돌을 확인한다. 이전 비공개 설정으로 저장한 사진이 있다면 공개 전환 여부를 확인한 뒤 별도로 처리한다. 기존 상품 이미지는 동일 URL에서 조회되는지 검증한다.

실제 Resend 수신, Cloudflare R2 및 운영 검증은 프런트 작업 완료 후 별도 QA로 진행한다.
