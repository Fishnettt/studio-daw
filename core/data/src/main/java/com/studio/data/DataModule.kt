package com.studio.data

// Storage boundary for local projects (JSON manifests + WAV takes).
//
// Phase P0 deliberately ships no persistence: Moshi schemas, the project
// directory layout and file I/O all arrive in P1. The module exists now so that
// app -> data dependencies are fixed from the first commit.
