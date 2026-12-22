# Hosting analysis: can this run on the internet for little or nothing?

2026-12-22. Follows "Use by others" and "When to look at this again" in `2026-12-13_1256-transport-analysis.md`: what would
it cost to put the application on the internet, and what has to change first?

**Status:** analysis only. Nothing here is implemented or deployed.

## Conclusion

**Not as the code stands.** In a load test, 40 connections that asked for a large image and never read it crashed the
server, and it stayed down (see "Under load"). Don't put it on a public address, a tunnel included, until that is fixed.

**Once it is, $0 to about €6 a month covers a small audience that can put up with queues**, not unpredictable traffic. The
application suits cheap hosting: one 56 KB jar, no database, and no state between requests, so it can also run as several
instances. But rendering is all CPU: more users means paying for more of it, whatever is fixed.

| Option | Cost | Code change to run | Main catch |
|---|---|---|---|
| **Oracle Cloud Always Free VM** | $0 | none, behind a proxy on the VM | Oracle may reclaim an idle VM; capacity is not guaranteed |
| **This machine + Cloudflare Tunnel** | $0 plus electricity | none | only up while this machine is; strangers' renders run on it |
| **Small paid VPS** (Hetzner) | ~€6/month + VAT | none, behind a proxy | not free; smallest plans were marked unavailable |
| Google Cloud Run | $0 at low traffic, then per use | listen address, port, container | only 1 GiB of free egress; a bill can grow |
| Render free | $0 | listen address, port, container | 0.1 CPU: about 10 times slower; sleeps; 5 GB of egress |

**Recommendation:** first limit what one request and all requests together can use. Then try it through a Cloudflare
Tunnel, and move it to an Oracle free VM. If Oracle's signup, capacity or reclaiming gets in the way, pay for a small VPS.
In all three, the server can keep listening on this machine only.

## What a render costs

### How it was measured

- **Machine:** Intel Xeon Gold 5118 (2.3 GHz), pinned to 1, 2 or 4 hardware threads with `taskset`, to stand in for a small
  server. JDK 25, packaged jar, `-Xmx256m`.
- **Requests:** one at a time from a local script, after warm-up. Default views unless stated.
- **CPU time** is that of the server process. Compressed sizes were computed by the script; the server does not compress.

### Compute and size, on one thread

| Render | CPU, 1920×1080 | CPU, 3840×2160 | Sent, 1920×1080 | Same, gzipped |
|---|---|---|---|---|
| Julia | 0.25 s | 0.9 s | 4.1 MB | 0.34–0.41 MB |
| Mandelbrot | 0.6 s | 2.4 s | 4.1 MB | 0.11–0.15 MB |
| Mandelbrot, seahorse valley, zoom 2e-5 | 1.6 s | | 4.1 MB | 1.0 MB |
| Mandelbrot, seahorse valley, zoom 1e-2 | 4.5 s | | 4.1 MB | 0.37 MB |
| Mandelbrot, entirely inside the set | 5.4 s | | 4.1 MB | under 0.01 MB |
| Squared-Divided | 2.1 s | 8.5 s | 4.1 MB | 0.11–0.17 MB |
| Multiplied-Exponent | 34 s | 137 s | 4.1 MB | 0.16–0.22 MB |

Exports are cheap to send (0.6 MB at 7680×4320, 3.4 MB at 15360×15360 for Mandelbrot) but not to compute: 9 and 63
CPU-seconds.

Peak memory (RSS) was 136 MB on 1 thread and about 220 MB on 2 and 4, including a 15360² export, with one request
at a time. That says little about many at once: see "Under load".

**Two things follow:**

- **Egress runs out before CPU** on the metered platforms, because screen renders are sent uncompressed. Gzip would cut
  them by 4 to 40 times in these views.
- **The thread count is wrong for small servers.** `THREAD_COUNT` is `processors - 2`, so 1, 2 and 3 vCPUs all get one
  render thread. `-XX:ActiveProcessorCount=4` on a 2 vCPU server gives two threads without a code change.

## Under load

The server was pinned to 2 hardware threads with `-XX:ActiveProcessorCount=4` (two render threads) and `-Xmx256m`, to stand
in for a 2 vCPU machine. The clients were a script on the same machine.

### Many users at once

The same default Mandelbrot at 1920×1080, all requested together. All completed, in about the same time as each other:

| Requests | 2 render threads: each done after | 14 render threads (16 hardware threads, `-Xmx1g`) |
|---|---|---|
| 1 | 0.3 s | 0.1 s |
| 5 | 1.6 s | |
| 20 | 6.2 s | 0.9 s |
| 50 | 15.2 s | |
| 100 | | 4.2 s |
| Renders per second | 3.3 | 22 |

### An expensive render ahead of a cheap one

The same Mandelbrot, 0.3 s on its own, requested 3 s after a Multiplied-Exponent render had started:

| Already running | The Mandelbrot took |
|---|---|
| 1920×1080 | 14.5 s |
| 3840×2160 | 39 s |
| 15360×15360 | 40% done after 150 s, when the test gave up |

After 20 renders of 15360×15360 were abandoned after 1 s, the Mandelbrot took 9 s.

### Clients that never read

| Idle connections asking for | 20 | 40 | 80 | 200 |
|---|---|---|---|---|
| `julia` at 15360×15360 | served others | **crashed** | | |
| `randomized` at 15360×15360 | served others | **crashed** | | |
| `julia` at 1920×1080 | served others | served others | served others | served others |

The crash was an `OutOfMemoryError` that reached the JDK server's `HTTP-Dispatcher` thread, after which the process exited.
Nothing restarts it.

### Why

- **No limit on requests in progress.** Each can hold 256 finished columns, about 8 MB at full height (12 MB for
  `randomized`). A bigger heap only raises the number of connections needed.
- **One first-in, first-out render queue** (`OrderedStreamer` into one fixed pool). A request with slow columns fills it, and
  everyone else waits behind them. Nothing gives each request a share of the CPU.
- **No timeouts.** A client that stops reading keeps its request, and its memory, as long as it stays connected.

### Capacity, even once fixed

| On 2 vCPUs | Renders per second |
|---|---|
| Default Mandelbrot, 1080p | 3.3 (measured) |
| Mandelbrot at 4.5 CPU-seconds | about 0.4 (calculated) |
| Multiplied-Exponent, 1080p | about 0.06 (calculated) |

With users who each render every 10 s, that is about 30 on the default view and about 4 on the deeper one.

## Options

Prices and limits as of 2026-12-22. They change often: several of the offers below got worse this year.

### Oracle Cloud Always Free

From [Oracle's Always Free page](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm):

- **Arm (A1):** 2 OCPUs and 12 GB of memory in total. Plenty for this application.
  [Reported](https://www.infoq.com/news/2026/07/oracle-cloud-free-tier-limits/) as halved from 4 and 24 in June 2026.
- **AMD micro:** two VMs, each 1/8 OCPU (burstable), 1 GB, 50 Mbps. Likely too slow for this.
- **Egress:** 10 TB a month, or about 2.4 million uncompressed 1080p renders.
- **Idle reclaiming:** Oracle may reclaim an instance whose CPU (95th percentile), network and memory use all stay under
  20% for 7 days. A quiet fractal site on a 12 GB VM would meet all three. Upgrading to Pay As You Go is often suggested
  to avoid this; the page offers it for capacity errors and says Always Free resources stay free, but I did not confirm
  that it stops reclaiming.
- **Capacity:** "out of host capacity" errors are possible when creating the VM.

The Arm cores were not measured. The jar runs on an Arm JDK as it is.

### This machine, behind a Cloudflare Tunnel

`cloudflared` runs next to the server and connects out to Cloudflare, which serves the public address over HTTPS. No open
port, no change to the code, and this machine's speed.

- A permanent address needs a domain managed by Cloudflare. `README.md` links to `fojfractal.francoisauger.ca`, so there
  may already be a domain to use.
- [Timeouts](https://developers.cloudflare.com/fundamentals/reference/connection-limits/): 125 s without data from the
  server ends a request. The renders are streamed, so they should be unaffected; not tried. URLs are limited to 16 KB,
  far below the server's 384 KB (`CONSTRAINTS.md`). That is still thousands of digits of precision for deep zooms.
- [Cloudflare's terms](https://www.cloudflare.com/service-specific-terms-application-services/) let it limit free plans that
  serve a disproportionate share of large files. A small fractal site is unlikely to matter to them, but it is their call.
- Electricity was not measured.

### Small paid VPS

[Hetzner](https://www.hetzner.com/cloud/): CAX11 (2 Arm vCPUs, 4 GB) from €6.49, CX23 (2 x86 vCPUs, 4 GB) €5.99, both a
month, with IPv4, without VAT, and 20 TB of traffic in the EU. The page marked them as not available when read, so check
before planning on it. Any similar VPS would do: this needs no special features.

### Google Cloud Run

[Pricing](https://cloud.google.com/run/pricing), request-based billing: each month 180,000 vCPU-seconds, 360,000
GiB-seconds and 2 million requests are free, plus 1 GiB of egress within North America. Then, in us-central1, $0.000024
per vCPU-second, and [$0.12 per GiB](https://cloud.google.com/vpc/network-pricing) of egress to North America.

- **CPU is generous:** roughly 300,000 default Mandelbrot renders at 1080p, or 5,000 Multiplied-Exponent ones.
- **Egress is not:** about 260 uncompressed 1080p renders. Beyond that, 1,000 renders cost about $0.45. Small, but
  unbounded if someone scripts requests, so set a maximum number of instances and a budget alert.
- **Needs:** a container; listening on all addresses and on the port Cloud Run gives.
- [Responses over 32 MiB](https://docs.cloud.google.com/run/quotas) must be streamed. The pixel stream declares its length,
  so large renders (about 16.7 million pixels and up) would probably have to drop it.
- Time is billed while a request lasts, including while a slow client reads.

### Render free

[Free web service](https://render.com/docs/free): 0.1 CPU, 512 MB, 750 hours a month. It sleeps after 15 minutes without
traffic and takes about a minute to wake. [Egress is 5 GB a month](https://render.com/docs/outbound-bandwidth), about 1,200
uncompressed 1080p renders.

At a tenth of a CPU, expect about 6 s for the default Mandelbrot at 1080p and several minutes for Multiplied-Exponent.
This is extrapolated, not measured. Its advantage: without a payment method, it stops instead of billing.

### Not examined closely

[Fly.io](https://docs.fly.io/about/pricing) lists a 512 MB shared-CPU machine at $3.69 a month, and a free plan with $5 of
monthly credit once a card is added, which would cover it. Worth a look if Oracle fails; shared CPU speed is unknown.

## Before it goes public

In order of importance. Sizes beyond those measured are extrapolated from the table in "What a render costs". None of
these fixes has been built or tested.

**Without these it can be taken down at will:**

1. **Limit renders in progress, or the memory they hold,** and answer 503 beyond that. `main.js` has to show a "busy"
   message. A limit per client belongs here or in the proxy.
2. **Lower the maximum size.** `MAX_WIDTH` and `MAX_HEIGHT` allow 15360×15360, 28 times the pixels of 4K. For
   Multiplied-Exponent that is about **65 CPU-minutes from one `GET`**. A public limit of about 4K (8.3 million pixels),
   settable by a system property, keeps local use as it is. A smaller size also means less memory per request.
3. **Time out stalled clients.** Without this, idle connections can hold every slot that item 1 allows.
4. **Remove `/randomized`, or cap it small.** It costs almost no CPU, sends 3 bytes per pixel (708 MB at the largest size)
   and random bytes do not compress: an easy way to use up an egress allowance.

**For it to stay usable with several users:**

5. **Share the CPU fairly.** A smaller column window alone won't do it, because slow columns would still get as many turns
   as fast ones. Shares have to be by CPU time: for example a few render slots, each with its own threads, leaving the
   operating system to divide the CPU.
6. **Cache the default views.** Every visitor's first render of a fractal at a given size is identical.

**Also:**

7. **Put TLS and a proxy in front** (Caddy, nginx or the tunnel). The JDK documents its server as meant for testing and
   development. The proxy can apply rate limits, and the server can stay on the loopback address.
8. **Compress the pixel stream,** by gzip in the server or the proxy. Check that the image still sweeps in as it arrives
   (a compressor buffers unless flushed), and that a cut-off render is still noticed once there is no `Content-Length`.
9. **Restart the server if it exits** (systemd or the like), and keep the JVM flags explicit: `-Xmx`, and
   `-XX:ActiveProcessorCount` on small servers.

The `DoubleComplex` mode is there for comparisons and costs more CPU for the same image: worth turning off in public.

## Growing beyond one machine

The server keeps no state, so any instance can serve any request, and a load balancer is enough. Each instance needs the
limits above. Renders differ in cost by more than 100 times, so balancing by request count would spread the load badly.
The free offers above don't give several useful instances.

## Outlook

Deep zoom (`2026-12-13_1646-precision-for-zooming.md`) would raise the iteration cap and cost about 1.5 times as much per
step, so renders could get many times more expensive. That favours a machine with a fixed price over paying by the second,
and makes a limit on work, not just on size, worth having.

Moving the computation into the browser would make hosting a static site, free almost anywhere. It was not considered:
the point of the project is Java on the back-end.

## Limits of these numbers

- Nothing was deployed. Cloud vCPUs, especially Arm and shared ones, may be noticeably faster or slower than one pinned
  thread here.
- One run per case after warm-up.
- The load test ran on localhost, with its clients on the same machine. No proxy or tunnel was in between, which might
  absorb some slow clients; not tested. The crash threshold is only known to be between 20 and 40 connections at 256 MB.
- Provider limits come from the pages linked above, read on 2026-12-22. Cloudflare Tunnel being free, Oracle's signup
  requirements and domain prices were not checked on the providers' own pages.
- Traffic is unknown. "Light use" means at most a few thousand renders a month.

## Sources

Linked where used. Also: [Oracle free tier reduction (DEV)](https://dev.to/tinyvpslab/oracle-free-tier-limits-2026-the-a1-halving-15ki),
[Cloudflare Tunnel guide](https://flaviocopes.com/cloudflare-tunnel/).

## Performance scorecard: screen renders

The default Mandelbrot view, rendered for the screen. "Per render" is 1920×1080 (2.07 megapixels). Everything but CPU
time is the same on any hardware.

| Metric | Per pixel | Per render |
|---|---|---|
| Work (iterations) | 52 | 108 million |
| CPU time (reference core: 5.5 ns per iteration) | 0.29 µs | 0.59 s |
| Bandwidth, as sent | 2 bytes | 4.1 MB (33 Mbit) |
| Server memory for finished columns, at most (calculated) | | 0.55 MB |

- **CPU time on other hardware:** 0.108 × the nanoseconds one core takes per iteration, in seconds. The reference core is
  one vCPU of a 2.3 GHz Xeon Gold 5118.
- **Other sizes:** work, CPU time and bandwidth grow in proportion to the pixels. The server's column memory grows with
  the height.
- **Process memory:** the server peaked at 136 MB in one-thread runs that included this render among larger ones.
