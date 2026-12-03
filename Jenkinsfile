pipeline {
  agent any
  tools { jdk 'temurin-21' }
  stages {
    stage('Backend') {
      steps { sh 'gradle -p backend clean assemble --no-daemon' }
    }
    stage('Frontend') {
      steps {
        sh 'corepack pnpm install --frozen-lockfile'
        sh 'corepack pnpm build'
      }
    }
    stage('Container images') {
      steps { sh 'docker compose build city-api sensor-simulator' }
    }
  }
}
