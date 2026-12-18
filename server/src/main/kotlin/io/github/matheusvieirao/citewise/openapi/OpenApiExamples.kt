package io.github.matheusvieirao.citewise.openapi

object OpenApiExamples {
    const val VALIDATION_PROBLEM = """
        {
          "type": "urn:citewise:problem:validation-failed",
          "title": "Request validation failed",
          "status": 400,
          "detail": "One or more request fields are invalid.",
          "instance": "/api/v1/documents",
          "code": "VALIDATION_FAILED",
          "errors": [
            {
              "field": "text",
              "message": "text must not be blank"
            }
          ]
        }
    """

    const val REQUEST_TOO_LARGE_PROBLEM = """
        {
          "type": "urn:citewise:problem:request-too-large",
          "title": "Request body too large",
          "status": 413,
          "detail": "The request body exceeds the configured size limit.",
          "instance": "/api/v1/documents",
          "code": "REQUEST_TOO_LARGE"
        }
    """
}
