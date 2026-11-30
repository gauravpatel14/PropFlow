package com.realestate.crm;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InputTest {
    @Test
    void validatesMoneyBoundariesWithoutRounding() {
        assertEquals(new BigDecimal("99999999999999.99"),new Input(Map.of("budget",new BigDecimal("99999999999999.99"))).amount("budget",true,false,14));
        assertThrows(ApiError.class,() -> new Input(Map.of("budget",new BigDecimal("100000000000000.00"))).amount("budget",true,false,14));
        assertThrows(ApiError.class,() -> new Input(Map.of("budget",new BigDecimal("1.001"))).amount("budget",true,false,14));
        assertThrows(ApiError.class,() -> new Input(Map.of("price",0)).amount("price",true,true,14));
    }

    @Test
    void keepsAccountPasswordsVerbatim() {
        assertEquals(" pass word ",new Input(Map.of("password"," pass word ")).password(true));
        assertThrows(ApiError.class,() -> new Input(Map.of()).password(true));
    }

    @Test
    void validatesLocalAndInternationalPhoneNumbers() {
        assertEquals("9876543210",new Input(Map.of("phone","9876543210")).phone());
        assertEquals("+919876543210",new Input(Map.of("phone","+919876543210")).phone());
        assertThrows(ApiError.class,() -> new Input(Map.of("phone","123456789")).phone());
    }
}
