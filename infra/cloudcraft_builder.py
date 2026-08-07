#!/usr/bin/env python3
"""
Cloudcraft Architecture Diagram Generator & REST API Integrator
Python 3 standard library only (no pip dependencies required)
"""

import json
import os
import sys
import uuid
import urllib.request
import urllib.error

class CloudcraftBuilder:
    def __init__(self, name="Architecture Diagram"):
        self.name = name
        self.nodes = []
        self.edges = []
        self._node_count = 0

    def _generate_id(self, prefix="node"):
        self._node_count += 1
        return f"{prefix}-{uuid.uuid4().hex[:8]}"

    def add_node(self, node_type: str, name: str, x: int, y: int, z: int = 0, **kwargs) -> str:
        """Add a generic Cloudcraft node."""
        node_id = self._generate_id(prefix=node_type)
        node = {
            "id": node_id,
            "type": node_type,
            "name": name,
            "x": x,
            "y": y,
            "z": z,
            **kwargs
        }
        self.nodes.append(node)
        return node_id

    def add_ec2(self, name: str, x: int, y: int, z: int = 0, instance_type: str = "t3.medium", platform: str = "linux") -> str:
        """Add an EC2 instance node."""
        return self.add_node("ec2", name, x, y, z, instanceType=instance_type, platform=platform)

    def add_rds(self, name: str, x: int, y: int, z: int = 0, engine: str = "mysql", instance_type: str = "db.t3.medium") -> str:
        """Add an RDS database node."""
        return self.add_node("rds", name, x, y, z, engine=engine, instanceType=instance_type)

    def add_elb(self, name: str, x: int, y: int, z: int = 0, elb_type: str = "application") -> str:
        """Add a Load Balancer (ELB/ALB) node."""
        return self.add_node("elb", name, x, y, z, elbType=elb_type)

    def add_s3(self, name: str, x: int, y: int, z: int = 0) -> str:
        """Add an S3 Bucket node."""
        return self.add_node("s3", name, x, y, z)

    def add_lambda(self, name: str, x: int, y: int, z: int = 0) -> str:
        """Add a Lambda function node."""
        return self.add_node("lambda", name, x, y, z)

    def add_cloudfront(self, name: str, x: int, y: int, z: int = 0) -> str:
        """Add CloudFront CDN node."""
        return self.add_node("cloudfront", name, x, y, z)

    def add_vpc(self, name: str, x: int, y: int, z: int = 0, width: int = 10, height: int = 10) -> str:
        """Add a VPC container block."""
        return self.add_node("vpc", name, x, y, z, width=width, height=height)

    def add_edge(self, from_id: str, to_id: str, color: str = "blue", label: str = "") -> str:
        """Connect two nodes with a line/edge."""
        edge_id = self._generate_id(prefix="edge")
        edge = {
            "id": edge_id,
            "from": from_id,
            "to": to_id,
            "color": color
        }
        if label:
            edge["label"] = label
        self.edges.append(edge)
        return edge_id

    def build_payload(self) -> dict:
        """Generate the full blueprint payload dictionary."""
        return {
            "name": self.name,
            "data": {
                "grid": "infinite",
                "nodes": self.nodes,
                "edges": self.edges
            }
        }

    def save_json(self, filepath: str):
        """Save blueprint JSON locally for manual Cloudcraft import."""
        payload = self.build_payload()
        with open(filepath, "w", encoding="utf-8") as f:
            json.dump(payload, f, indent=2, ensure_ascii=False)
        print(f"Saved local blueprint JSON to: {filepath}")

    # API Methods
    @staticmethod
    def _api_request(url: str, api_key: str, method: str = "GET", payload: dict = None):
        headers = {
            "Authorization": f"Bearer {api_key}",
            "Content-Type": "application/json"
        }
        data = json.dumps(payload).encode("utf-8") if payload else None
        req = urllib.request.Request(url, data=data, headers=headers, method=method)

        try:
            with urllib.request.urlopen(req) as resp:
                response_body = resp.read().decode("utf-8")
                return json.loads(response_body) if response_body else {}
        except urllib.error.HTTPError as e:
            error_msg = e.read().decode("utf-8")
            print(f"API Error [{e.code}]: {error_msg}", file=sys.stderr)
            raise

    def create_remote_blueprint(self, api_key: str) -> dict:
        """Create a new blueprint on Cloudcraft via REST API."""
        url = "https://api.cloudcraft.co/blueprint"
        payload = self.build_payload()
        res = self._api_request(url, api_key, method="POST", payload=payload)
        print(f"Successfully created Cloudcraft Blueprint ID: {res.get('id', 'N/A')}")
        return res

    def update_remote_blueprint(self, api_key: str, blueprint_id: str) -> dict:
        """Update an existing Cloudcraft blueprint via REST API."""
        url = f"https://api.cloudcraft.co/blueprint/{blueprint_id}"
        payload = self.build_payload()
        res = self._api_request(url, api_key, method="PUT", payload=payload)
        print(f"Successfully updated Cloudcraft Blueprint ID: {blueprint_id}")
        return res

    @staticmethod
    def export_image(api_key: str, blueprint_id: str, format: str = "png", output_file: str = "diagram.png"):
        """Export Cloudcraft blueprint as PNG or SVG image for embedding into Markdown."""
        url = f"https://api.cloudcraft.co/blueprint/{blueprint_id}/{format}?grid=true&style=isometric"
        headers = {"Authorization": f"Bearer {api_key}"}
        req = urllib.request.Request(url, headers=headers, method="GET")

        try:
            with urllib.request.urlopen(req) as resp:
                image_data = resp.read()
                with open(output_file, "wb") as f:
                    f.write(image_data)
                print(f"Successfully exported diagram image to: {output_file}")
        except urllib.error.HTTPError as e:
            print(f"Export Error [{e.code}]: {e.read().decode('utf-8')}", file=sys.stderr)
            raise


# Example Usage Demonstration
if __name__ == "__main__":
    print("Building sample AWS 3-Tier Architecture Cloudcraft Blueprint...")
    
    builder = CloudcraftBuilder("Production AWS Architecture")

    # Add Nodes
    cf = builder.add_cloudfront("CDN", x=0, y=0)
    alb = builder.add_elb("ALB Public", x=5, y=0)
    web1 = builder.add_ec2("Web Server 1", x=10, y=-3, instance_type="t3.large")
    web2 = builder.add_ec2("Web Server 2", x=10, y=3, instance_type="t3.large")
    db = builder.add_rds("MySQL Primary", x=16, y=0, engine="mysql", instance_type="db.r6g.large")
    s3 = builder.add_s3("Static Assets S3", x=5, y=6)

    # Add Edges (Connections)
    builder.add_edge(cf, alb, color="blue", label="HTTPS")
    builder.add_edge(alb, web1, color="green")
    builder.add_edge(alb, web2, color="green")
    builder.add_edge(web1, db, color="purple", label="MySQL 3306")
    builder.add_edge(web2, db, color="purple", label="MySQL 3306")
    builder.add_edge(cf, s3, color="orange", label="Origin")

    # Save to local JSON file
    json_path = os.path.join(os.path.dirname(__file__), "sample_blueprint.json")
    builder.save_json(json_path)

    # If API Key is provided via env var, send to Cloudcraft API
    api_key = os.getenv("CLOUDCRAFT_API_KEY")
    if api_key:
        print("\nSending Blueprint to Cloudcraft REST API...")
        result = builder.create_remote_blueprint(api_key)
        bp_id = result.get("id")
        if bp_id:
            img_path = os.path.join(os.path.dirname(__file__), "architecture.png")
            builder.export_image(api_key, bp_id, format="png", output_file=img_path)
    else:
        print("\n[NOTE] CLOUDCRAFT_API_KEY environment variable not set.")
        print("To push directly to Cloudcraft API, set CLOUDCRAFT_API_KEY and run again.")
