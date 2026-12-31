package showroomz.api.admin.home.controller;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import showroomz.api.admin.home.docs.AdminHomeControllerDocs;
import showroomz.api.admin.home.dto.AdminHomeDto;
import showroomz.api.admin.home.service.AdminHomeAssembler;

@RestController
@RequestMapping("/v1/admin")
@RequiredArgsConstructor
public class AdminHomeController implements AdminHomeControllerDocs {

    private final AdminHomeAssembler homeAssembler;

    @Override
    @GetMapping("/home")
    public ResponseEntity<AdminHomeDto.Home> getHome() {
        return ResponseEntity.ok(homeAssembler.getHome());
    }

    @Override
    @GetMapping("/home/schedule")
    public ResponseEntity<AdminHomeDto.Schedule> getSchedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(homeAssembler.getSchedule(from, to));
    }

    @Override
    @GetMapping("/badges")
    public ResponseEntity<AdminHomeDto.Badges> getBadges() {
        return ResponseEntity.ok(homeAssembler.getBadges());
    }
}
