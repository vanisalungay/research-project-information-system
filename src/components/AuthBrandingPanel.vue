<template>
  <aside class="auth-brand" aria-label="Mindanao State University at Naawan">
    <span class="auth-brand__ring auth-brand__ring--top" aria-hidden="true"></span>
    <span class="auth-brand__ring auth-brand__ring--side" aria-hidden="true"></span>
    <span class="auth-brand__ring auth-brand__ring--bottom" aria-hidden="true"></span>
    <span class="auth-brand__ring auth-brand__ring--inner" aria-hidden="true"></span>

    <div class="auth-brand__content">
      <span class="auth-brand__logo">
        <img :src="rpsLogo" alt="Research and Publication Services, Mindanao State University at Naawan logo" />
      </span>

      <h1 class="auth-brand__title">Research Project Information System</h1>
      <span class="auth-brand__accent" aria-hidden="true"></span>

      <p class="auth-brand__tagline">Research and Publication Services</p>
      <p class="auth-brand__school">Mindanao State University at Naawan</p>
    </div>
  </aside>
</template>

<script setup>
// The panel's classes live in the shared authentication stylesheet, so Sign In and
// Sign Up render exactly the same branding block.
import '@/assets/auth.css'
import rpsLogo from '@/assets/images/rps-logo.png'
</script>
