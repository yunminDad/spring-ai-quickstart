-- =====================================================================
-- Spring AI Quickstart 8단계: 실무형 PostgreSQL ERP 스키마 + 500건 시드 데이터
-- 실행 대상 DB: spring_ai_db (PostgreSQL 17)
-- =====================================================================

DROP TABLE IF EXISTS order_items CASCADE;
DROP TABLE IF EXISTS orders CASCADE;
DROP TABLE IF EXISTS products CASCADE;
DROP TABLE IF EXISTS customers CASCADE;
DROP TABLE IF EXISTS employees CASCADE;
DROP TABLE IF EXISTS departments CASCADE;
DROP TABLE IF EXISTS ai_sql_audit_log CASCADE;

-- 1. 부서 (departments)
CREATE TABLE departments (
    dept_id      SERIAL PRIMARY KEY,
    dept_name    VARCHAR(50) NOT NULL UNIQUE,
    region       VARCHAR(30) NOT NULL,
    annual_quota BIGINT NOT NULL
);
COMMENT ON TABLE departments IS '영업 부서 정보 (연간 매출 목표 포함)';

-- 2. 영업 담당 직원 (employees)
CREATE TABLE employees (
    emp_id    SERIAL PRIMARY KEY,
    emp_name  VARCHAR(50) NOT NULL,
    position  VARCHAR(30) NOT NULL,
    dept_id   INT NOT NULL REFERENCES departments(dept_id),
    hire_date DATE NOT NULL
);
COMMENT ON TABLE employees IS '영업 담당 직원 정보 (소속 부서 FK)';

-- 3. 고객사 / 고객 (customers)
CREATE TABLE customers (
    customer_id   SERIAL PRIMARY KEY,
    customer_name VARCHAR(80) NOT NULL,
    grade         VARCHAR(20) NOT NULL CHECK (grade IN ('VIP', 'GOLD', 'SILVER', 'BRONZE')),
    city          VARCHAR(30) NOT NULL,
    industry      VARCHAR(40) NOT NULL,
    joined_date   DATE NOT NULL
);
COMMENT ON TABLE customers IS '고객사 정보 (등급: VIP/GOLD/SILVER/BRONZE, 지역, 업종)';

-- 4. 상품 (products)
CREATE TABLE products (
    product_id   SERIAL PRIMARY KEY,
    product_name VARCHAR(100) NOT NULL,
    category     VARCHAR(40) NOT NULL,
    unit_price   INT NOT NULL,
    cost_price   INT NOT NULL,
    stock_qty    INT NOT NULL
);
COMMENT ON TABLE products IS '판매 상품 정보 (카테고리, 정가, 원가, 재고)';

-- 5. 주문 헤더 (orders)
CREATE TABLE orders (
    order_id         SERIAL PRIMARY KEY,
    order_no         VARCHAR(30) NOT NULL UNIQUE,
    customer_id      INT NOT NULL REFERENCES customers(customer_id),
    emp_id           INT NOT NULL REFERENCES employees(emp_id),
    order_date       DATE NOT NULL,
    status           VARCHAR(20) NOT NULL CHECK (status IN ('COMPLETED', 'RETURNED', 'CANCELLED', 'PENDING')),
    discount_percent INT NOT NULL DEFAULT 0,
    total_amount     BIGINT NOT NULL DEFAULT 0
);
COMMENT ON TABLE orders IS '주문 마스터 (상태: COMPLETED 완료, RETURNED 반품, CANCELLED 취소, PENDING 대기)';

-- 6. 주문 상세 (order_items)
CREATE TABLE order_items (
    item_id    SERIAL PRIMARY KEY,
    order_id   INT NOT NULL REFERENCES orders(order_id) ON DELETE CASCADE,
    product_id INT NOT NULL REFERENCES products(product_id),
    quantity   INT NOT NULL,
    unit_price INT NOT NULL,
    line_total BIGINT NOT NULL
);
COMMENT ON TABLE order_items IS '주문별 상품 상세 내역 (수량, 단가, 품목 소계)';

-- 7. AI SQL 실행 감사 로그 (앱 계정 전용 — ai_readonly는 접근 불가)
CREATE TABLE ai_sql_audit_log (
    audit_id      BIGSERIAL PRIMARY KEY,
    executed_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    sql_text      TEXT NOT NULL,
    status        VARCHAR(20) NOT NULL,
    row_count     INT,
    duration_ms   BIGINT,
    error_message TEXT
);

CREATE INDEX idx_orders_order_date ON orders(order_date);
CREATE INDEX idx_orders_status ON orders(status);
CREATE INDEX idx_orders_customer ON orders(customer_id);
CREATE INDEX idx_orders_emp ON orders(emp_id);
CREATE INDEX idx_order_items_order ON order_items(order_id);
CREATE INDEX idx_order_items_product ON order_items(product_id);

-- =====================================================================
-- 시드 데이터 적재 (재현 가능한 의사난수 setseed 사용)
-- =====================================================================

INSERT INTO departments (dept_name, region, annual_quota) VALUES
    ('엔터프라이즈영업팀', '서울', 1200000000),
    ('금융사업팀',         '서울',  950000000),
    ('공공사업팀',         '대전',  800000000),
    ('중견기업영업팀',     '경기',  700000000),
    ('남부지사영업팀',     '부산',  600000000);

INSERT INTO employees (emp_name, position, dept_id, hire_date) VALUES
    ('김철수', '부장', 1, '2018-03-02'),
    ('이영희', '과장', 1, '2020-07-15'),
    ('박민수', '대리', 1, '2022-04-01'),
    ('정수진', '차장', 2, '2019-01-10'),
    ('최동현', '과장', 2, '2021-05-03'),
    ('강지은', '대리', 2, '2023-02-14'),
    ('윤서준', '부장', 3, '2017-09-01'),
    ('한미래', '과장', 3, '2020-11-09'),
    ('송태양', '사원', 3, '2024-03-04'),
    ('오현우', '차장', 4, '2019-08-19'),
    ('배수아', '과장', 4, '2021-10-01'),
    ('임도윤', '대리', 4, '2023-06-12'),
    ('조하늘', '부장', 5, '2018-11-05'),
    ('신유진', '과장', 5, '2021-03-15'),
    ('권민재', '대리', 5, '2023-09-01');

INSERT INTO products (product_name, category, unit_price, cost_price, stock_qty) VALUES
    ('클라우드 마이그레이션 패키지', '클라우드',   4500000, 2600000,  50),
    ('쿠버네티스 운영 매니지드',     '클라우드',   3200000, 1800000,  80),
    ('하이브리드 백업 스토리지',     '클라우드',   1800000,  950000, 120),
    ('멀티클라우드 모니터링 Pro',    '클라우드',   2200000, 1100000,  90),
    ('사내 문서 RAG 검색 엔진',      'AI솔루션',   6500000, 3400000,  40),
    ('AI 고객상담 챗봇 라이선스',    'AI솔루션',   3800000, 1900000,  65),
    ('AI 코드리뷰 에이전트 팩',      'AI솔루션',   2900000, 1400000,  75),
    ('문서 OCR/이미지 분석 API',     'AI솔루션',   2400000, 1200000, 100),
    ('제로트러스트 접근제어 게이트', '보안',       5200000, 2900000,  45),
    ('DB 암호화 및 감사 솔루션',     '보안',       4100000, 2100000,  55),
    ('API 보안 방화벽(WAF)',         '보안',       3300000, 1750000,  70),
    ('엔드포인트 위협 탐지(EDR)',    '보안',       1900000, 1000000, 140),
    ('실시간 데이터 파이프라인',     '데이터',     4800000, 2500000,  50),
    ('BI 대시보드 엔터프라이즈',     '데이터',     2700000, 1300000,  85),
    ('PostgreSQL 고가용성 클러스터', '데이터',     3600000, 1850000,  60),
    ('데이터 품질 거버넌스 툴킷',    '데이터',     3100000, 1600000,  65),
    ('Spring Boot 아키텍처 진단',    '컨설팅',     5500000, 2800000,  30),
    ('AI 전환(AX) 전략 컨설팅',      '컨설팅',     8000000, 4200000,  20),
    ('레거시 자바 현대화 워크숍',    '컨설팅',     2500000, 1150000,  45),
    ('성능 튜닝 및 장애 대응 지원',  '컨설팅',     3000000, 1500000,  40);

-- 60개 실무형 고객사 생성
DO $$
DECLARE
    i INT;
    prefixes TEXT[] := ARRAY['한빛','미래','태양','청솔','대한','글로벌','스마트','넥스트','코어','프라임','에이펙스','비전','유니온','메가','신성'];
    suffixes TEXT[] := ARRAY['테크','솔루션','시스템즈','금융','바이오','물류','커머스','제조','에너지','네트웍스','홀딩스','데이터'];
    cities   TEXT[] := ARRAY['서울','경기','부산','대전','대구','인천','광주'];
    inds     TEXT[] := ARRAY['IT/SW','금융','제조','유통/커머스','공공/기관','헬스케어','물류'];
    grades   TEXT[] := ARRAY['VIP','GOLD','SILVER','BRONZE'];
    g TEXT;
BEGIN
    PERFORM setseed(0.42);
    FOR i IN 1..60 LOOP
        IF i <= 10 THEN g := 'VIP';
        ELSIF i <= 25 THEN g := 'GOLD';
        ELSIF i <= 45 THEN g := 'SILVER';
        ELSE g := 'BRONZE';
        END IF;

        INSERT INTO customers (customer_name, grade, city, industry, joined_date)
        VALUES (
            prefixes[((i - 1) % array_length(prefixes, 1)) + 1]
                || suffixes[((i * 3) % array_length(suffixes, 1)) + 1]
                || ' ' || LPAD(i::TEXT, 2, '0'),
            g,
            cities[((i * 5) % array_length(cities, 1)) + 1],
            inds[((i * 7) % array_length(inds, 1)) + 1],
            DATE '2022-01-01' + ((random() * 1400)::INT)
        );
    END LOOP;
END $$;

-- 2026년 1월~12월 주문 500건 + 주문상세(주문당 1~3개 품목, 약 1,000건) 생성
DO $$
DECLARE
    o INT;
    v_order_id INT;
    v_cust_id INT;
    v_emp_id INT;
    v_order_date DATE;
    v_status TEXT;
    v_discount INT;
    v_item_count INT;
    v_prod_id INT;
    v_qty INT;
    v_unit_price INT;
    v_subtotal BIGINT;
    v_total BIGINT;
    r DOUBLE PRECISION;
    j INT;
BEGIN
    PERFORM setseed(0.2026);
    FOR o IN 1..500 LOOP
        v_cust_id := 1 + floor(random() * 60)::INT;
        v_emp_id := 1 + floor(random() * 15)::INT;
        v_order_date := DATE '2026-01-01' + floor(random() * 360)::INT;

        r := random();
        IF r < 0.78 THEN v_status := 'COMPLETED';
        ELSIF r < 0.88 THEN v_status := 'RETURNED';
        ELSIF r < 0.94 THEN v_status := 'CANCELLED';
        ELSE v_status := 'PENDING';
        END IF;

        v_discount := (ARRAY[0, 0, 0, 5, 10, 15, 20])[1 + floor(random() * 7)::INT];

        INSERT INTO orders (order_no, customer_id, emp_id, order_date, status, discount_percent, total_amount)
        VALUES (
            'ORD-2026-' || LPAD(o::TEXT, 4, '0'),
            v_cust_id,
            v_emp_id,
            v_order_date,
            v_status,
            v_discount,
            0
        )
        RETURNING order_id INTO v_order_id;

        v_item_count := 1 + floor(random() * 3)::INT;
        v_subtotal := 0;

        FOR j IN 1..v_item_count LOOP
            v_prod_id := 1 + floor(random() * 20)::INT;
            v_qty := 1 + floor(random() * 4)::INT;
            SELECT unit_price INTO v_unit_price FROM products WHERE product_id = v_prod_id;

            INSERT INTO order_items (order_id, product_id, quantity, unit_price, line_total)
            VALUES (v_order_id, v_prod_id, v_qty, v_unit_price, v_unit_price::BIGINT * v_qty);

            v_subtotal := v_subtotal + (v_unit_price::BIGINT * v_qty);
        END LOOP;

        v_total := ROUND(v_subtotal * (100 - v_discount) / 100.0);
        UPDATE orders SET total_amount = v_total WHERE order_id = v_order_id;
    END LOOP;
END $$;

-- =====================================================================
-- 실무 보안 핵심: AI Text-to-SQL 전용 읽기 전용 계정 (ai_readonly)
--  - 업무 6개 테이블에 대해서만 SELECT 허용 (INSERT/UPDATE/DELETE/DROP 원천 차단)
--  - 감사 로그(ai_sql_audit_log) 및 세션 테이블 접근 원천 차단
-- =====================================================================
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_readonly') THEN
        CREATE ROLE ai_readonly LOGIN PASSWORD 'ai_readonly_pw';
    ELSE
        ALTER ROLE ai_readonly WITH LOGIN PASSWORD 'ai_readonly_pw';
    END IF;
END $$;

REVOKE ALL ON DATABASE spring_ai_db FROM PUBLIC;
GRANT CONNECT ON DATABASE spring_ai_db TO ai_readonly;
GRANT USAGE ON SCHEMA public TO ai_readonly;
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM ai_readonly;
GRANT SELECT ON departments, employees, customers, products, orders, order_items TO ai_readonly;
