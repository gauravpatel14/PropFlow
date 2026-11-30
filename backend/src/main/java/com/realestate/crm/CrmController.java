package com.realestate.crm;

import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class CrmController {
    record Login(@NotBlank @Email @Size(max=254) String email,@NotBlank @Size(max=72) String password) {}
    private final AuthService auth;
    private final ReadService reads;
    private final RecordService records;
    private final Reminders reminders;
    private final LoginLimit loginLimit;

    CrmController(AuthService auth,ReadService reads,RecordService records,Reminders reminders,LoginLimit loginLimit) {
        this.auth=auth; this.reads=reads; this.records=records; this.reminders=reminders; this.loginLimit=loginLimit;
    }

    @PostMapping("/auth/login")
    Map<String,Object> login(@Valid @RequestBody Login login,HttpServletRequest request) {
        loginLimit.attempt(request.getRemoteAddr());
        return auth.login(Input.email(login.email()),login.password());
    }

    @GetMapping("/auth/me")
    Staff me(@AuthenticationPrincipal Session session) { return session.user(); }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Session session) { auth.logout(session); }

    @GetMapping("/options")
    Map<String,Object> options(@AuthenticationPrincipal Session session) { return reads.options(session.user()); }

    @GetMapping("/{key}")
    Map<String,Object> list(@PathVariable String key,@RequestParam Map<String,String> params,@AuthenticationPrincipal Session session) {
        return reads.list(key,session.user(),params);
    }

    @GetMapping("/{key}/{id:\\d+}")
    Map<String,Object> get(@PathVariable String key,@PathVariable long id,@AuthenticationPrincipal Session session) {
        return reads.one(key,id,session.user());
    }

    @PostMapping("/{key}")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@PathVariable String key,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Session session) {
        return records.create(key,session.user(),new Input(body));
    }

    @PutMapping("/{key}/{id:\\d+}")
    Map<String,Object> edit(@PathVariable String key,@PathVariable long id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Session session) {
        return records.update(key,id,session.user(),new Input(body));
    }

    @DeleteMapping("/{key}/{id:\\d+}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable String key,@PathVariable long id,@AuthenticationPrincipal Session session) {
        records.delete(key,id,session.user());
    }

    @PatchMapping("/{key}/{id:\\d+}/{action}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void patch(@PathVariable String key,@PathVariable long id,@PathVariable String action,@RequestBody(required=false) Map<String,Object> body,@AuthenticationPrincipal Session session) {
        records.patch(key,id,action,session.user(),new Input(body == null ? Map.of() : body));
    }

    @PatchMapping("/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll(@AuthenticationPrincipal Session session) { reminders.readAll(session.user()); }

    @GetMapping("/{key:leads|customers}/{id}/related")
    List<Map<String,Object>> related(@PathVariable String key,@PathVariable long id,@AuthenticationPrincipal Session session) {
        return reads.related(key,id,session.user());
    }

    @GetMapping("/{key:leads|customers}/{id}/communications")
    List<Map<String,Object>> communications(@PathVariable String key,@PathVariable long id,@AuthenticationPrincipal Session session) {
        return reads.communications(key,id,session.user());
    }

    @PostMapping("/{key:leads|customers}/{id}/communications")
    @ResponseStatus(HttpStatus.CREATED)
    void communicate(@PathVariable String key,@PathVariable long id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Session session) {
        records.communicate(key,id,session.user(),new Input(body));
    }

    @GetMapping("/leads/{id}/activities")
    List<Map<String,Object>> activities(@PathVariable long id,@AuthenticationPrincipal Session session) { return reads.activities(id,session.user()); }

    @PostMapping("/leads/{id}/properties")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void link(@PathVariable long id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Session session) {
        records.linkProperty(id,new Input(body).id("propertyId",true),session.user());
    }

    @GetMapping("/dashboard/summary")
    Map<String,Object> dashboard(@AuthenticationPrincipal Session session) { return reads.summary(session.user()); }

    @GetMapping("/reports/{report}")
    Map<String,Object> report(@PathVariable String report,@RequestParam Map<String,String> params,@AuthenticationPrincipal Session session) {
        return reads.report(report,session.user(),params);
    }
}
