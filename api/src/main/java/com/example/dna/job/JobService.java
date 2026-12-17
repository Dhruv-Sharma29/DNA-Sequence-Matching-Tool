package com.example.dna.job;

import com.example.dna.core.crispr.CrisprSearch.OffTarget;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/**
 * Runs searches as jobs: small ones in the request thread, large ones on a
 * small bounded pool, reporting progress over SSE.
 *
 * <p>ponytail: jobs live in memory (the most recent {@code retained}) and are
 * lost on restart; a database would only be needed for job history.
 */
@Service
public class JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);

    public enum Status { QUEUED, RUNNING, DONE, FAILED }

    /** The search itself: reports how many of its {@code total} units are done, returns result rows. */
    public interface Work {
        List<OffTarget> run(IntConsumer progress);
    }

    public static final class Job {
        private final String id = UUID.randomUUID().toString();
        private final Instant created = Instant.now();
        private final int total;
        private volatile Status status = Status.QUEUED;
        private volatile int done;
        private volatile List<OffTarget> rows = List.of();
        private volatile boolean truncated;
        private volatile String error;
        private final List<SseEmitter> listeners = new ArrayList<>(); // guarded by this

        Job(int total) {
            this.total = total;
        }

        public String id() { return id; }
        public Status status() { return status; }
        public List<OffTarget> rows() { return rows; }
        public boolean truncated() { return truncated; }
        public String error() { return error; }
        public boolean finished() { return status == Status.DONE || status == Status.FAILED; }

        public Map<String, Object> summary() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("jobId", id);
            m.put("status", status);
            m.put("done", done);
            m.put("total", total);
            if (status == Status.DONE) {
                m.put("rows", rows.size());
                m.put("truncated", truncated);
            }
            if (error != null) m.put("error", error);
            m.put("created", created.toString());
            return m;
        }
    }

    private final ExecutorService pool;
    private final Map<String, Job> jobs;
    private final int maxRows;

    public JobService(@Value("${genomescan.jobs.threads:2}") int threads,
                      @Value("${genomescan.jobs.queue:20}") int queue,
                      @Value("${genomescan.jobs.retained:200}") int retained,
                      @Value("${genomescan.jobs.max-rows:100000}") int maxRows) {
        AtomicInteger n = new AtomicInteger();
        this.pool = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(queue), r -> {
            Thread t = new Thread(r, "search-job-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        this.jobs = Collections.synchronizedMap(new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Job> eldest) {
                return size() > retained;
            }
        });
        this.maxRows = maxRows;
    }

    /** Run in the calling thread; the finished job is kept so its results can be paged. */
    public Job runNow(int total, Work work) {
        Job job = new Job(total);
        jobs.put(job.id, job);
        execute(job, work);
        return job;
    }

    /** Queue the work; 503 if the queue is full. */
    public Job submit(int total, Work work) {
        Job job = new Job(total);
        jobs.put(job.id, job);
        try {
            pool.execute(() -> execute(job, work));
        } catch (RejectedExecutionException e) {
            jobs.remove(job.id);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Too many searches queued; try again shortly");
        }
        return job;
    }

    public Job get(String id) {
        Job job = jobs.get(id);
        if (job == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such job (jobs are kept in memory and expire): " + id);
        return job;
    }

    /** SSE: "progress" events while running, then one "done" event; the stream then closes. */
    public SseEmitter events(String id) {
        Job job = get(id);
        SseEmitter emitter = new SseEmitter(TimeUnit.MINUTES.toMillis(10));
        synchronized (job) {
            if (job.finished()) {
                send(emitter, "done", job);
                emitter.complete();
            } else {
                job.listeners.add(emitter);
                send(emitter, "progress", job);
            }
        }
        emitter.onCompletion(() -> { synchronized (job) { job.listeners.remove(emitter); } });
        emitter.onTimeout(emitter::complete);
        return emitter;
    }

    private void execute(Job job, Work work) {
        job.status = Status.RUNNING;
        broadcast(job, "progress");
        try {
            List<OffTarget> rows = work.run(d -> {
                job.done = d;
                broadcast(job, "progress");
            });
            if (rows.size() > maxRows) {
                job.truncated = true;
                rows = rows.subList(0, maxRows);
            }
            job.rows = List.copyOf(rows);
            job.status = Status.DONE;
        } catch (IllegalArgumentException e) {
            job.error = e.getMessage();
            job.status = Status.FAILED;
        } catch (RuntimeException e) {
            log.error("Search job {} failed", job.id, e);
            job.error = "Internal error";
            job.status = Status.FAILED;
        }
        synchronized (job) {
            for (SseEmitter e : List.copyOf(job.listeners)) {
                send(e, "done", job);
                e.complete();
            }
            job.listeners.clear();
        }
    }

    private void broadcast(Job job, String event) {
        synchronized (job) {
            for (SseEmitter e : List.copyOf(job.listeners)) send(e, event, job);
        }
    }

    private void send(SseEmitter emitter, String event, Job job) {
        try {
            emitter.send(SseEmitter.event().name(event).data(job.summary()));
        } catch (IOException | IllegalStateException e) {
            emitter.completeWithError(e); // client went away; onCompletion removes it
        }
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }
}
