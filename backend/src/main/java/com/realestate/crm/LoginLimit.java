package com.realestate.crm;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class LoginLimit {
    private record Window(long minute, int count) {}
    private final ConcurrentHashMap<String,Window> clients = new ConcurrentHashMap<>();

    void attempt(String address) {
        long minute = Instant.now().getEpochSecond()/60;
        clients.compute(address,(key,window) -> {
            if (window==null || window.minute()!=minute) return new Window(minute,1);
            if (window.count()>=20) throw new ApiError(429,"Too many sign-in attempts. Try again in a minute.");
            return new Window(minute,window.count()+1);
        });
    }

    @Scheduled(fixedDelay=60000)
    void clean() {
        long minute = Instant.now().getEpochSecond()/60;
        clients.entrySet().removeIf(entry -> entry.getValue().minute()<minute);
    }
}
