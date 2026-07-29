import time
import os
import sys
import base64
import urllib.request
import urllib.error
import json
from datetime import datetime

# ==============================================================================
# Jenkins Polling & Load Measurement Script
# ==============================================================================
# This script polls Jenkins every 10 seconds, fetches only job names and colors,
# and measures the load (network bandwidth, response times, request frequency).
# ==============================================================================

# Default configurations
DEFAULT_USER = "admin"
DEFAULT_URL = "https://wassub.example.com/jenkins" # Please modify this if your Jenkins URL is different
API_TOKEN = "1152a99edf2e75633bf071aea389096c5e"
POLL_INTERVAL = 10  # seconds

def get_input(prompt, default):
    value = input(f"{prompt} [{default}]: ").strip()
    return value if value else default

def print_banner():
    print("=" * 65)
    print("      Jenkins API Polling & Server Load Measurement Tool")
    print("=" * 65)

def main():
    print_banner()
    
    # Get configuration from environment or interactive user input
    jenkins_url = os.environ.get("JENKINS_URL")
    username = os.environ.get("JENKINS_USER")
    
    # If run interactively and not set in env, ask user
    if not jenkins_url:
        jenkins_url = get_input("Enter Jenkins Base URL", DEFAULT_URL)
    if not username:
        username = get_input("Enter Jenkins Username", DEFAULT_USER)
        
    # Clean URL format
    jenkins_url = jenkins_url.rstrip('/')
    
    # 1. API endpoint that fetches ALL jobs but filters only name and color using tree query parameter.
    # This reduces Jenkins server-side JSON serialization CPU usage and network payload.
    filtered_api_url = f"{jenkins_url}/api/json?tree=jobs[name,color]"
    
    # 2. Endpoint without filter to compare the load/payload size (we'll fetch once for comparison if possible)
    unfiltered_api_url = f"{jenkins_url}/api/json"

    print(f"\nTarget Jenkins URL: {jenkins_url}")
    print(f"Target API Endpoint: {filtered_api_url}")
    print(f"Polling Interval: {POLL_INTERVAL} seconds")
    print("Press Ctrl+C to stop polling and view aggregate load statistics.\n")
    print("-" * 65)
    print(f"{'Timestamp':<20} | {'Status':<7} | {'Latency':<8} | {'Bytes Recv':<10} | {'Jobs Count'}")
    print("-" * 65)

    # Statistical counters
    total_requests = 0
    successful_requests = 0
    failed_requests = 0
    total_bytes_received = 0
    total_latency = 0.0
    
    # Prepare authorization header
    auth_str = f"{username}:{API_TOKEN}"
    auth_b64 = base64.b64encode(auth_str.encode('utf-8')).decode('utf-8')
    headers = {
        "Authorization": f"Basic {auth_b64}",
        "User-Agent": "JenkinsPollLoadTester/1.0"
    }

    # Fetch once without filter to estimate load reduction comparison
    unfiltered_size = 0
    try:
        req = urllib.request.Request(unfiltered_api_url, headers=headers)
        with urllib.request.urlopen(req, timeout=5) as response:
            unfiltered_size = len(response.read())
    except Exception:
        # If unfiltered endpoint fails or is blocked, we just won't show comparison details
        pass

    try:
        while True:
            start_time = time.time()
            timestamp = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
            status = "UNKNOWN"
            bytes_received = 0
            jobs_count = 0
            error_msg = ""

            req = urllib.request.Request(filtered_api_url, headers=headers)
            try:
                with urllib.request.urlopen(req, timeout=5) as response:
                    raw_data = response.read()
                    bytes_received = len(raw_data)
                    latency = (time.time() - start_time) * 1000 # ms
                    
                    data = json.loads(raw_data.decode('utf-8'))
                    jobs = data.get("jobs", [])
                    jobs_count = len(jobs)
                    
                    status = "SUCCESS"
                    successful_requests += 1
                    total_bytes_received += bytes_received
                    total_latency += latency
                    
                    # Print current status
                    print(f"{timestamp} | \033[92m{status:<7}\033[0m | {latency:6.1f}ms | {bytes_received:9}B | {jobs_count} jobs")
                    
                    # Optional: Print jobs and their colors
                    # for job in jobs:
                    #     print(f"  - {job.get('name')}: {job.get('color')}")
                    
            except urllib.error.HTTPError as e:
                latency = (time.time() - start_time) * 1000
                status = f"HTTP {e.code}"
                failed_requests += 1
                error_msg = e.reason
                print(f"{timestamp} | \033[91m{status:<7}\033[0m | {latency:6.1f}ms | {'N/A':>10} | Error: {error_msg}")
            except urllib.error.URLError as e:
                latency = (time.time() - start_time) * 1000
                status = "CONN_ERR"
                failed_requests += 1
                error_msg = str(e.reason)
                print(f"{timestamp} | \033[91m{status:<7}\033[0m | {latency:6.1f}ms | {'N/A':>10} | Error: {error_msg}")
            except Exception as e:
                latency = (time.time() - start_time) * 1000
                status = "SYS_ERR"
                failed_requests += 1
                error_msg = str(e)
                print(f"{timestamp} | \033[91m{status:<7}\033[0m | {latency:6.1f}ms | {'N/A':>10} | Error: {error_msg}")

            total_requests += 1
            
            # Sleep for the remainder of the 10s interval
            elapsed = time.time() - start_time
            sleep_time = max(0.1, POLL_INTERVAL - elapsed)
            time.sleep(sleep_time)

    except KeyboardInterrupt:
        print("\n\nPolling stopped by user. Calculating load report...")
        
    # Print Load statistics Report
    print("=" * 65)
    print("                        LOAD ANALYSIS REPORT")
    print("=" * 65)
    print(f"Total Polling Duration:    {total_requests * POLL_INTERVAL} seconds")
    print(f"Total Requests Executed:   {total_requests}")
    print(f"  - Successful Requests:   {successful_requests}")
    print(f"  - Failed Requests:       {failed_requests}")
    print(f"Success Rate:              {(successful_requests/max(1, total_requests))*100:.2f}%")
    
    if successful_requests > 0:
        avg_latency = total_latency / successful_requests
        print(f"Average Response Time:     {avg_latency:.2f} ms")
        print(f"Total Data Transferred:    {total_bytes_received / 1024:.2f} KB")
        print(f"Average Response Size:     {total_bytes_received / successful_requests:.2f} bytes")
        
        # Load Optimization & Comparison Analysis
        if unfiltered_size > 0:
            bytes_saved_per_req = unfiltered_size - (total_bytes_received / successful_requests)
            percent_saved = (bytes_saved_per_req / unfiltered_size) * 100
            print(f"\n[Load Optimization Analysis]")
            print(f"  - Unfiltered Full API response size (estimate): {unfiltered_size / 1024:.2f} KB")
            print(f"  - Filtered API response size (actual):          {total_bytes_received / successful_requests / 1024:.2f} KB")
            print(f"  - Network Bandwidth Saved:                     {percent_saved:.1f}% ({bytes_saved_per_req / 1024:.2f} KB per request)")
            print(f"  - Estimated server CPU overhead reduction:      Significant (avoided parsing full tree of builds/actions)")
        else:
            print("\n[Load Optimization Info]")
            print("  - Using `?tree=jobs[name,color]` keeps the payload minimal, only returning name & color properties.")
            print("  - This drastically reduces both serialization overhead on Jenkins' JVM and network transfer rates.")
            
        # Calculation of long-term load projection
        req_per_day = (24 * 3600) / POLL_INTERVAL
        projected_size_day = (total_bytes_received / successful_requests) * req_per_day / (1024 * 1024)
        print(f"\n[Long-term Load Projection (at 10s intervals)]")
        print(f"  - Requests per 24 hours: {int(req_per_day)}")
        print(f"  - Network Traffic / Day: {projected_size_day:.2f} MB")
        
    print("=" * 65)

if __name__ == "__main__":
    main()
