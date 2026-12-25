from http.server import HTTPServer, BaseHTTPRequestHandler


class HealthHandler(BaseHTTPRequestHandler):

    def do_GET(self):

        status = {
            "/health": 200,
            "/unhealthy": 503
        }.get(self.path, 404)

        self.send_response(status)

        self.end_headers()


HTTPServer(
    ("0.0.0.0", 9091),
    HealthHandler
).serve_forever()