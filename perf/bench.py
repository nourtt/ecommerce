#!/usr/bin/env python3
"""Times store pages over HTTP, one request at a time.

usage: bench.py http://localhost:8080 [requests per page]
Expects the data from seed-products.sql. Prints the median and 95th percentile in milliseconds.
"""
import statistics
import sys
import time
import urllib.parse
import urllib.request

PAGES = [
    ("Search, 8 matches", {"q": "folding walnut teapot"}),
    ("Search, hundreds of matches", {"q": "walnut teapot"}),
    ("Search, thousands of matches", {"q": "lamp"}),
    ("Search, over half the catalog", {"q": "made"}),
    ("Search, no match", {"q": "zzzz"}),
    ("Search within a category", {"q": "walnut teapot", "category": "aisle-7"}),
    ("All products, newest", {}),
    ("All products, by price", {"sort": "PRICE_LOW"}),
    ("All products, by name", {"sort": "NAME"}),
    ("One category", {"category": "aisle-7"}),
    ("All products, page 5,000", {"page": "4999"}),
]


def fetch(url):
    start = time.perf_counter()
    with urllib.request.urlopen(url, timeout=30) as response:
        response.read()
    return (time.perf_counter() - start) * 1000


base = sys.argv[1].rstrip("/")
count = int(sys.argv[2]) if len(sys.argv) > 2 else 20
urls = [(name, f"{base}/products?{urllib.parse.urlencode(params)}") for name, params in PAGES]

for _ in range(5):  # let the JVM and the database warm up
    for _, url in urls:
        fetch(url)

print(f"{'page':<32}{'median':>9}{'p95':>9}")
for name, url in urls:
    times = sorted(fetch(url) for _ in range(count))
    print(f"{name:<32}{statistics.median(times):>9.1f}{times[int(len(times) * 0.95)]:>9.1f}")
