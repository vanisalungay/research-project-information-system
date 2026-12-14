<template>
  <!-- One Manage Dean flow, used by both administration screens. The details dialog is the
       same ManageDeanModal everywhere; Replace Dean opens the same locked Create Dean
       Account form and completes the succession in one backend call. -->
  <ManageDeanModal
    v-if="!replacing"
    :assignment="assignment"
    @close="$emit('close')"
    @replace="startReplacement"
  />

  <CreateUserModal
    v-else
    :key="`replacement-${assignment.id}`"
    initial-role="DEAN"
    lock-role
    :initial-designation="assignment.designation || 'Dean'"
    :initial-college="assignment.assignedCollege || ''"
    lock-college
    :replacement-assignment-id="assignment.id"
    college-authority
    @close="$emit('close')"
    @created="onCreated"
  />
</template>

<script setup>
/**
 * Shared Manage Dean workflow mounted by both Dean Role Management and User Accounts so
 * the details, action, validation and result stay identical. The backend creates or
 * reuses the account, transfers pending endorsements and closes the outgoing appointment
 * in one transaction; the form stays open after success so the credentials can be read
 * and copied, and a reused account shows no temporary password.
 */
import { ref } from 'vue'
import ManageDeanModal from '@/views/Admin/ManageDeanModal.vue'
import CreateUserModal from '@/views/Admin/CreateUserModal.vue'

const props = defineProps({
  /** The ACTIVE appointment being managed. */
  assignment: { type: Object, required: true },
})

const emit = defineEmits(['close', 'changed'])

const replacing = ref(false)

function startReplacement() {
  if (String(props.assignment?.status || '').toUpperCase() !== 'ACTIVE') return
  replacing.value = true
}

/** The replacement completed; the page reloads while the credentials stay on screen. */
function onCreated(info) {
  emit('changed', info)
}
</script>
