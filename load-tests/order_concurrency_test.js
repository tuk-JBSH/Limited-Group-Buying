import http from 'k6/http';
import { check, sleep } from 'k6';

// STEP 2: 1,000 ~ 2,000 동시 주문 요청 부하 테스트 시나리오
export const options = {
    scenarios: {
        concurrent_orders: {
            executor: 'shared-iterations',
            vus: 100, // 100개의 동시 가상 사용자(Virtual Users)
            iterations: 1000, // 총 1,000건의 주문 요청
            maxDuration: '30s',
        },
    },
    thresholds: {
        http_req_duration: ['p(95)<1000'], // p95 응답시간 목표 1초 이내
        http_req_failed: ['rate<0.1'], // 에러율 임계치
    },
};

const BASE_URL = 'http://host.docker.internal:8080/api/v1';

export default function () {
    const payload = JSON.stringify({
        gid: 1,
        qty: 1,
        deliveryAddress: '서울특별시 강남구 테헤란로 123',
    });

    const params = {
        headers: {
            'Content-Type': 'application/json',
            'Authorization': `Bearer test-token-${__VU}`,
        },
    };

    const res = http.post(`${BASE_URL}/orders`, payload, params);

    check(res, {
        'status is 201 or 409': (r) => r.status === 201 || r.status === 409,
    });
}
