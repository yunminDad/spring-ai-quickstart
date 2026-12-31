-- =====================================================================
-- [8단계 실무 리팩터링] 하드코딩 제거를 위한 DB 메타데이터(DD) & 공통코드 적용
-- 기존 주문(500건) 및 ai_session 데이터는 유지하면서 무중단 적용 가능
-- =====================================================================

-- 1. 모든 업무 테이블 컬럼에 한글 COMMENT 등록 (Single Source of Truth)
COMMENT ON COLUMN departments.dept_id      IS '부서ID';
COMMENT ON COLUMN departments.dept_name    IS '부서명';
COMMENT ON COLUMN departments.region       IS '지역';
COMMENT ON COLUMN departments.annual_quota IS '연간목표매출';

COMMENT ON COLUMN employees.emp_id    IS '사원ID';
COMMENT ON COLUMN employees.emp_name  IS '사원명';
COMMENT ON COLUMN employees.position  IS '직급';
COMMENT ON COLUMN employees.dept_id   IS '부서ID';
COMMENT ON COLUMN employees.hire_date IS '입사일';

COMMENT ON COLUMN customers.customer_id   IS '고객ID';
COMMENT ON COLUMN customers.customer_name IS '고객사명';
COMMENT ON COLUMN customers.grade         IS '고객등급';
COMMENT ON COLUMN customers.city          IS '도시';
COMMENT ON COLUMN customers.industry      IS '업종';
COMMENT ON COLUMN customers.joined_date   IS '가입일';

COMMENT ON COLUMN products.product_id   IS '상품ID';
COMMENT ON COLUMN products.product_name IS '상품명';
COMMENT ON COLUMN products.category     IS '카테고리';
COMMENT ON COLUMN products.unit_price   IS '단가';
COMMENT ON COLUMN products.cost_price   IS '원가';
COMMENT ON COLUMN products.stock_qty    IS '재고수량';

COMMENT ON COLUMN orders.order_id         IS '주문ID';
COMMENT ON COLUMN orders.order_no         IS '주문번호';
COMMENT ON COLUMN orders.customer_id      IS '고객ID';
COMMENT ON COLUMN orders.emp_id           IS '사원ID';
COMMENT ON COLUMN orders.order_date       IS '주문일';
COMMENT ON COLUMN orders.status           IS '주문상태';
COMMENT ON COLUMN orders.discount_percent IS '할인율(%)';
COMMENT ON COLUMN orders.total_amount     IS '총금액';

COMMENT ON COLUMN order_items.item_id    IS '품목ID';
COMMENT ON COLUMN order_items.order_id   IS '주문ID';
COMMENT ON COLUMN order_items.product_id IS '상품ID';
COMMENT ON COLUMN order_items.quantity   IS '수량';
COMMENT ON COLUMN order_items.unit_price IS '단가';
COMMENT ON COLUMN order_items.line_total IS '품목소계';

-- 2. 실무 공통코드 테이블 (common_codes)
CREATE TABLE IF NOT EXISTS common_codes (
    group_code  VARCHAR(40) NOT NULL,
    code_value  VARCHAR(40) NOT NULL,
    code_name   VARCHAR(80) NOT NULL,
    sort_order  INT NOT NULL DEFAULT 0,
    description VARCHAR(200),
    PRIMARY KEY (group_code, code_value)
);
COMMENT ON TABLE common_codes IS '전사 공통코드 마스터 (주문상태, 고객등급 등 코드값과 한글명 매핑)';
COMMENT ON COLUMN common_codes.group_code  IS '코드그룹';
COMMENT ON COLUMN common_codes.code_value  IS '코드값';
COMMENT ON COLUMN common_codes.code_name   IS '코드명';
COMMENT ON COLUMN common_codes.sort_order  IS '정렬순서';
COMMENT ON COLUMN common_codes.description IS '설명';

INSERT INTO common_codes (group_code, code_value, code_name, sort_order, description) VALUES
    ('ORDER_STATUS',   'COMPLETED', '완료',        1, '정상 결제 및 매출 확정 주문'),
    ('ORDER_STATUS',   'RETURNED',  '반품',        2, '고객 반품 처리된 주문'),
    ('ORDER_STATUS',   'CANCELLED', '취소',        3, '결제 전/후 취소된 주문'),
    ('ORDER_STATUS',   'PENDING',   '대기',        4, '처리 대기 중인 주문'),
    ('CUSTOMER_GRADE', 'VIP',       '최우수(VIP)', 1, '최우수 핵심 고객사'),
    ('CUSTOMER_GRADE', 'GOLD',      '우수(GOLD)',  2, '우수 거래 고객사'),
    ('CUSTOMER_GRADE', 'SILVER',    '일반(SILVER)',3, '일반 거래 고객사'),
    ('CUSTOMER_GRADE', 'BRONZE',    '신규(BRONZE)',4, '신규/소규모 고객사')
ON CONFLICT (group_code, code_value) DO UPDATE
    SET code_name = EXCLUDED.code_name,
        sort_order = EXCLUDED.sort_order,
        description = EXCLUDED.description;

-- 3. 실무 표준 용어/지표 데이터 사전 테이블 (data_dictionary)
--    실존 컬럼 외에 집계/파생 컬럼(total_sales, return_rate 등) 한글명과 KPI 공식을 DB에서 관리
CREATE TABLE IF NOT EXISTS data_dictionary (
    term_key      VARCHAR(60) PRIMARY KEY,
    korean_name   VARCHAR(80) NOT NULL,
    category      VARCHAR(30) NOT NULL,
    business_rule VARCHAR(300)
);
COMMENT ON TABLE data_dictionary IS '표준 용어 및 파생 지표(KPI) 데이터 사전 (DD)';
COMMENT ON COLUMN data_dictionary.term_key      IS '영문식별자';
COMMENT ON COLUMN data_dictionary.korean_name   IS '한글표시명';
COMMENT ON COLUMN data_dictionary.category      IS '분류';
COMMENT ON COLUMN data_dictionary.business_rule IS '비즈니스정의/계산공식';

INSERT INTO data_dictionary (term_key, korean_name, category, business_rule) VALUES
    ('year',             '연도',        'PERIOD', 'EXTRACT(YEAR FROM order_date)'),
    ('quarter',          '분기',        'PERIOD', 'EXTRACT(QUARTER FROM order_date)'),
    ('month',            '월',          'PERIOD', 'EXTRACT(MONTH FROM order_date)'),
    ('total_sales',      '총매출',      'KPI',    '완료(COMPLETED) 주문의 total_amount 합계 (원)'),
    ('total_revenue',    '총매출',      'KPI',    '완료(COMPLETED) 주문의 total_amount 합계 (원)'),
    ('sales',            '매출',        'KPI',    '완료(COMPLETED) 주문 매출 금액 (원)'),
    ('revenue',          '매출',        'KPI',    '완료(COMPLETED) 주문 매출 금액 (원)'),
    ('order_count',      '주문건수',    'KPI',    '조건에 해당하는 주문 건수 COUNT(DISTINCT order_id)'),
    ('total_orders',     '주문건수',    'KPI',    '전체 주문 건수'),
    ('return_count',     '반품건수',    'KPI',    'status = ''RETURNED'' 인 주문 건수'),
    ('returned_orders',  '반품건수',    'KPI',    'status = ''RETURNED'' 인 주문 건수'),
    ('return_rate',      '반품률(%)',   'KPI',    'ROUND(반품건수 * 100.0 / NULLIF(전체주문건수, 0), 2)'),
    ('achievement_rate', '달성률(%)',   'KPI',    'ROUND(완료매출합계 * 100.0 / NULLIF(annual_quota, 0), 2)'),
    ('avg_order_value',  '평균주문금액','KPI',    'ROUND(AVG(total_amount))'),
    ('profit',           '매출이익',    'KPI',    'SUM((unit_price - cost_price) * quantity)'),
    ('count',            '건수',        'METRIC', '집계 건수'),
    ('sum',              '합계',        'METRIC', '집계 합계'),
    ('avg',              '평균',        'METRIC', '집계 평균')
ON CONFLICT (term_key) DO UPDATE
    SET korean_name = EXCLUDED.korean_name,
        category = EXCLUDED.category,
        business_rule = EXCLUDED.business_rule;

-- ai_readonly 계정에 공통코드 및 데이터 사전 조회 권한 부여
GRANT SELECT ON common_codes, data_dictionary TO ai_readonly;
