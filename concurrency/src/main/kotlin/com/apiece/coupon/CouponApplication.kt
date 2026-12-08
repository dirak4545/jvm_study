package com.apiece.coupon

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan

@SpringBootApplication
@ConfigurationPropertiesScan
class CouponApplication

fun main(args: Array<String>) {
	runApplication<CouponApplication>(*args)
}
