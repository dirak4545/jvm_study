local stock = redis.call('GET', KEYS[1])
if not stock then
    -- Part 1에서 생성된 쿠폰의 재고 키를 최초 발급 요청에서 초기화한다.
    stock = ARGV[1]
    redis.call('SET', KEYS[1], stock)
end

if tonumber(stock) <= 0 then
    return 0
end

redis.call('DECR', KEYS[1])
return 1
