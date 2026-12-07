-- KEYS[1] = coupon:{id}:stock, KEYS[2] = coupon:{id}:users
-- ARGV[1] = DB 기준 남은 수량(재고 키가 없을 때만 사용), ARGV[2] = userId
-- 반환: 1 성공, 0 매진, -1 이미 발급

if redis.call('SISMEMBER', KEYS[2], ARGV[2]) == 1 then
    return -1
end

local stock = redis.call('GET', KEYS[1])
if not stock then
    stock = ARGV[1]
    redis.call('SET', KEYS[1], stock)
end

if tonumber(stock) <= 0 then
    return 0
end

redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[2])
return 1
