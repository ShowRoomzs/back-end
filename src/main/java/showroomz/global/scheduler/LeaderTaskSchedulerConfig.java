package showroomz.global.scheduler;

import org.springframework.boot.task.ThreadPoolTaskSchedulerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ScheduledFuture;

/**
 * {@code @Scheduled} 전부에 {@link SchedulerLeadership} 확인을 끼운다(66 매뉴얼 3-1). 스케줄러 클래스는 고치지 않는다.
 * {@code setTaskDecorator} 는 쓰지 않는다 — cron 의 다음 예약까지 감싸서, 한 번 건너뛰면 그 배치가 다시 돌지 않는다.
 */
@Configuration
public class LeaderTaskSchedulerConfig {

    @Bean
    public ThreadPoolTaskScheduler taskScheduler(ThreadPoolTaskSchedulerBuilder builder, SchedulerLeadership leadership) {
        return builder.configure(new LeaderTaskScheduler(leadership));
    }

    static class LeaderTaskScheduler extends ThreadPoolTaskScheduler {

        private final transient SchedulerLeadership leadership;

        LeaderTaskScheduler(SchedulerLeadership leadership) {
            this.leadership = leadership;
        }

        private Runnable gated(Runnable task) {
            return () -> {
                if (leadership.isLeader()) {
                    task.run();
                }
            };
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable task, Trigger trigger) {
            return super.schedule(gated(task), trigger);
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable task, Instant startTime) {
            return super.schedule(gated(task), startTime);
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Instant startTime, Duration period) {
            return super.scheduleAtFixedRate(gated(task), startTime, period);
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Duration period) {
            return super.scheduleAtFixedRate(gated(task), period);
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Instant startTime, Duration delay) {
            return super.scheduleWithFixedDelay(gated(task), startTime, delay);
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Duration delay) {
            return super.scheduleWithFixedDelay(gated(task), delay);
        }
    }
}
