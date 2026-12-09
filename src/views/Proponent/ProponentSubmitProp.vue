<template>
  <div v-if="modelValue" class="modal-backdrop">
    <div class="modal-container">
      <!-- HEADER -->
      <header class="modal-header">
        <div class="header-left">
          <h2>Submit New Proposal</h2>
          <span class="header-badge">Step 2 of 4</span>
        </div>
        <div class="header-actions">
          <button class="btn-download" @click="downloadForm">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
              <polyline points="7 10 12 15 17 10" />
              <line x1="12" y1="15" x2="12" y2="3" />
            </svg>
            DOWNLOAD
          </button>
          <button class="btn-download" @click="showEvalCriteria = true">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M9 11l3 3L22 4" />
              <path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11" />
            </svg>
            Evaluation Criteria
          </button>
          <button class="close-btn" @click="close">✕</button>
        </div>
      </header>

      <!-- PROGRESS BAR -->
      <div class="progress-bar">
        <!-- Step 1 (the Call for Proposal) is already done: it can be reopened to
             select a different call. -->
        <div class="progress-step completed" @click="$emit('goToStep', 1)">
          <span class="step-number">✓</span>
          <span class="step-label">Call for Proposal</span>
        </div>
        <div class="progress-line filled"></div>
        <div class="progress-step active">
          <span class="step-number">2</span>
          <span class="step-label">Proposal Details</span>
        </div>
        <div class="progress-line"></div>
        <div class="progress-step" @click="$emit('goToStep', 3)">
          <span class="step-number">3</span>
          <span class="step-label">Certification</span>
        </div>
        <div class="progress-line"></div>
        <div class="progress-step" @click="$emit('goToStep', 4)">
          <span class="step-number">4</span>
          <span class="step-label">Review & Submit</span>
        </div>
      </div>

      <!-- PROGRESS WITHIN PROPOSAL DETAILS -->
      <!-- The four main steps above are unchanged; this bar only shows how far the
           proponent is inside step 2, and lets them step back to a page already seen. -->
      <div class="substep-bar">
        <div class="substep-info">
          <span class="substep-title">Proposal Details</span>
          <span class="substep-count">Substep {{ currentSubstep }} of {{ substepCount }}</span>
        </div>
        <ol class="substep-dots"
          :aria-label="`Proposal details progress: substep ${currentSubstep} of ${substepCount}`">
          <li v-for="(substep, index) in SUBSTEPS" :key="substep.id">
            <button type="button" class="substep-dot"
              :class="{ 'is-active': currentSubstep === index + 1, 'is-done': currentSubstep > index + 1 }"
              :disabled="index + 1 >= currentSubstep"
              :aria-current="currentSubstep === index + 1 ? 'step' : undefined"
              :aria-label="`Substep ${index + 1} of ${substepCount}: ${substep.title}`"
              @click="goToSubstep(index + 1)">{{ index + 1 }}</button>
          </li>
        </ol>
        <span class="substep-name">{{ currentSubstepName }}</span>
      </div>

      <!-- VALIDATION ERROR BANNER.
           Every incomplete section is listed, with its own clickable heading and
           messages. Choosing one shows that page, scrolls to the field and
           highlights it; the entered values are untouched. -->
      <div v-if="showValidation && incompleteSections.length > 0" class="validation-banner" ref="errorBannerRef">
        <div class="banner-icon">⚠</div>
        <div class="banner-content">
          <strong>Please complete the highlighted sections before proceeding.</strong>
          <ul class="validation-section-list">
            <li v-for="(group, groupIndex) in incompleteSections" :key="group.ref || `other-${groupIndex}`" class="validation-section-group">
              <button
                type="button"
                class="validation-section-link"
                :aria-label="`Go to section ${group.number} ${group.title}`"
                @click="goToError(group.errors[0])"
              >
                Section {{ group.number }} – {{ group.title }}
              </button>
              <ul class="validation-field-list">
                <li v-for="(err, i) in group.errors" :key="i">
                  <a href="#" @click.prevent="goToError(err)">{{ err.message }}</a>
                </li>
              </ul>
            </li>
          </ul>
        </div>
      </div>

      <!-- BODY -->
      <div class="modal-body" ref="modalBodyRef">
        <!-- The call chosen in step 1. It stays visible so the proposal is always
             prepared for the right call, and it can be changed from here. -->
        <div v-if="selectedCallName" class="selected-call">
          <div class="selected-call-info">
            <span class="selected-call-label">Call for Proposal</span>
            <span class="selected-call-name">{{ selectedCallName }}</span>
            <span v-if="selectedCallDeadline" class="selected-call-deadline">
              Deadline: {{ selectedCallDeadline }}
            </span>
          </div>
          <button type="button" class="btn-change-call btn-edit" @click="$emit('goToStep', 1)">
            Change Call
          </button>
        </div>

        <!-- ===================== SUBSTEP 1 of 6: Project Profile =====================
             Step 2 is completed a page at a time. The panels below are consecutive
             slices of the existing sections: no field was moved, renamed or removed. -->
        <div v-show="currentSubstep === 1" class="substep-panel" data-substep="1">
        <!-- 1. Project Profile -->
        <section class="form-section" ref="section_project_profile">
          <div class="section-header">
            <span class="section-number">01</span>
            <h3>Project Profile</h3>
          </div>
          <div class="section-card">
            <div class="form-row">
              <div class="form-group form-group--program-title">
                <!-- Optional: the proponent may leave this empty. The control is the
                     form's own dropdown (a native select could not reliably show the
                     blue create option, and its popup would swallow a double click);
                     a double click - or the blue option - opens the existing inline
                     "new program title" input below. -->
                <label>Program Title</label>
                <ProgramTitleSelect v-model="programTitleChoice" :titles="existingProgramTitles"
                  :loading="programTitlesLoading" @change="onProgramTitleChoiceChange"
                  @create="startProgramTitleCreation" />
                <div v-if="programTitleChoice === CREATE_NEW_PROGRAM_TITLE" class="program-title-new-row">
                  <input ref="newProgramTitleInput" class="program-title-new-input"
                    v-model="proposal.program_title" placeholder="e.g. Community Development Program" />
                  <button type="button" class="program-title-new-cancel" @click="cancelProgramTitleCreation">
                    Cancel
                  </button>
                </div>
                <small v-if="programTitlesError" class="field-hint field-hint-error">{{ programTitlesError }}</small>
                <small v-else-if="programTitlesEmpty" class="field-hint">
                  No previously submitted program titles yet — choose "Create New Program Title" to add one.
                </small>
              </div>
              <div class="form-group" :class="{ 'has-error': showValidation && errors.project_title }">
                <label>Project Title <span class="req">*</span></label>
                <input v-model="proposal.project_title" placeholder="e.g. Community-Based Water Filtration System" />
                <span class="field-error" v-if="showValidation && errors.project_title">{{ errors.project_title
                  }}</span>
              </div>
            </div>
            <div class="form-row">
              <div class="form-group" :class="{ 'has-error': showValidation && errors.project_leader }">
                <label>Project Leader <span class="req">*</span></label>
                <input
                  v-model="proposal.project_leader"
                  placeholder="Dela Cruz, Juan, M., Jr."
                  @blur="proposal.project_leader = formatPersonName(proposal.project_leader)"
                />
                <PersonNameHint />
                <span class="field-error" v-if="showValidation && errors.project_leader">{{ errors.project_leader
                  }}</span>
              </div>
              <div class="form-group" :class="{ 'has-error': showValidation && errors.project_leader_sex }">
                <label>Sex <span class="req">*</span></label>
                <select v-model="proposal.project_leader_sex">
                  <option value="">Select Sex</option>
                  <option value="Male">Male</option>
                  <option value="Female">Female</option>
                  <option value="Other">Prefer not to say</option>
                </select>
                <span class="field-error" v-if="showValidation && errors.project_leader_sex">{{
                  errors.project_leader_sex }}</span>
              </div>
            </div>
            <div class="form-row three-col">
              <div class="form-group" :class="{ 'has-error': showValidation && errors.duration }">
                <label>Project Duration (Months) <span class="req">*</span></label>
                <select v-model="proposal.duration">
                  <option value="12">12 months</option>
                  <option value="24">24 months</option>
                  <option value="36">36 months</option>
                </select>
                <span class="field-error" v-if="showValidation && errors.duration">{{ errors.duration }}</span>
              </div>
              <div class="form-group" :class="{ 'has-error': showValidation && errors.start_date }">
                <label>Start Date <span class="req">*</span></label>
                <input type="date" v-model="proposal.start_date" />
                <span class="field-error" v-if="showValidation && errors.start_date">{{ errors.start_date }}</span>
              </div>
              <div class="form-group" :class="{ 'has-error': showValidation && errors.end_date }">
                <label>End Date <span class="req">*</span></label>
                <input
                  type="date"
                  v-model="proposal.end_date"
                  readonly
                  aria-readonly="true"
                  :class="{ 'input-calculated': calculatedEndDate }"
                />
                <small v-if="endDateMessage" class="field-hint">{{ endDateMessage }}</small>
                <span class="field-error" v-if="showValidation && errors.end_date">{{ errors.end_date }}</span>
              </div>
            </div>
            <div class="form-group" :class="{ 'has-error': showValidation && errors.department }">
              <label>Implementing College / Department <span class="req">*</span></label>

              <select v-model="proposal.department">
                <option value="">Select College / Department</option>
                <option value="College of Fisheries and Marine Sciences (CFMS)">
                  College of Fisheries and Marine Sciences (CFMS)
                </option>
                <option value="College of Environment and Life Sciences (CELS)">
                  College of Environment and Life Sciences (CELS)
                </option>
                <option value="College of Education and Social Sciences (CESS)">
                  College of Education and Social Sciences (CESS)
                </option>
                <option value="College of Business and Information Technology (CBIT)">
                  College of Business and Information Technology (CBIT)
                </option>
                <option value="Integrated Development School (IDS)">
                  Integrated Development School (IDS)
                </option>
              </select>

              <span class="field-error" v-if="showValidation && errors.department">
                {{ errors.department }}
              </span>
            </div>
            <div class="form-group" :class="{ 'has-error': showValidation && errors.address }">
              <label>Address <span class="req">*</span></label>
              <p v-if="proposal.legacy_address" class="field-note ac-note">
                Address saved in the previous format: &ldquo;{{ proposal.legacy_address }}&rdquo;. Please select the
                address parts below.
              </p>
              <div class="ac-grid">
                <!-- The Address section is Philippine-only: the country is part of the
                     form state (addressDetails.country) and is always the Philippines.
                     It stays visible so the address reads as a complete one, but there
                     is nothing to choose: the field is read-only, it is not in the tab
                     order and the proponent is never asked to touch it. Region is the
                     first control they answer. -->
                <div class="ac-field">
                  <label for="address-country">Country</label>
                  <input id="address-country" class="ac-readonly" type="text"
                    :value="addressDetails.country || PHILIPPINES.name" readonly aria-readonly="true"
                    tabindex="-1" />
                  <small class="field-hint">Set automatically.</small>
                </div>
                <div class="ac-field">
                  <label for="address-region">Region <span class="req">*</span></label>
                  <select v-if="!addressCascade.manual" id="address-region" :value="addressDetails.region"
                    :disabled="!addressCascade.regionEnabled"
                    @change="addressCascade.select('region', $event.target.value)">
                    <option value="">{{ addressCascade.placeholders.region }}</option>
                    <option v-for="region in addressCascade.regionOptions" :key="region.code" :value="region.name">
                      {{ regionLabel(region) }}
                    </option>
                  </select>
                  <input v-else id="address-region" type="text" :value="addressDetails.region"
                    placeholder="State / Region" @input="addressCascade.select('region', $event.target.value)" />
                </div>
                <div class="ac-field">
                  <!-- Province is only required where the region actually has
                       provinces (NCR has none, and an independent city has none
                       either - the placeholder explains it). -->
                  <label for="address-province">Province <span v-if="addressCascade.provinceEnabled"
                      class="req">*</span></label>
                  <select v-if="!addressCascade.manual" id="address-province" :value="addressDetails.province"
                    :disabled="!addressCascade.provinceEnabled"
                    @change="addressCascade.select('province', $event.target.value)">
                    <option value="">{{ addressCascade.placeholders.province }}</option>
                    <option v-for="province in addressCascade.provinceOptions" :key="province.code"
                      :value="province.name">{{ province.name }}</option>
                  </select>
                  <input v-else id="address-province" type="text" :value="addressDetails.province"
                    placeholder="Province / Administrative area"
                    @input="addressCascade.select('province', $event.target.value)" />
                </div>
                <div class="ac-field">
                  <label for="address-municipality">Municipality / City <span class="req">*</span></label>
                  <select v-if="!addressCascade.manual" id="address-municipality" :value="addressDetails.municipality"
                    :disabled="!addressCascade.cityEnabled"
                    @change="addressCascade.select('municipality', $event.target.value)">
                    <option value="">{{ addressCascade.placeholders.municipality }}</option>
                    <option v-for="city in addressCascade.cityOptions" :key="city.code" :value="city.name">
                      {{ cityLabel(city) }}
                    </option>
                  </select>
                  <input v-else id="address-municipality" type="text" :value="addressDetails.municipality"
                    placeholder="City / Municipality"
                    @input="addressCascade.select('municipality', $event.target.value)" />
                </div>
                <div class="ac-field">
                  <label for="address-barangay">Barangay <span class="req">*</span></label>
                  <select v-if="!addressCascade.manual && !addressCascade.manualBarangay" id="address-barangay"
                    :value="addressDetails.barangay" :disabled="!addressCascade.barangayEnabled"
                    @change="addressCascade.select('barangay', $event.target.value)">
                    <option value="">{{ addressCascade.placeholders.barangay }}</option>
                    <option v-for="barangay in addressCascade.barangayOptions" :key="barangay.code"
                      :value="barangay.name">{{ barangay.name }}</option>
                  </select>
                  <input v-else id="address-barangay" type="text" :value="addressDetails.barangay"
                    placeholder="Barangay" @input="addressCascade.select('barangay', $event.target.value)" />
                </div>
              </div>
              <p v-if="addressCascade.notice" class="field-note ac-note">
                {{ addressCascade.notice }}
                <button v-if="addressCascade.retryable" type="button" class="ac-retry"
                  @click="addressCascade.retry()">Retry</button>
              </p>
              <span class="field-error" v-if="showValidation && errors.address">{{ errors.address }}</span>
            </div>

            <div class="form-group" :class="{ 'has-error': showValidation && errors.contact }">
              <!-- The contact method dropdown is the field's own control: it sits
                   directly under the "Contact *" heading (no separate label) and
                   the value input appears below it once a method is selected. -->
              <label for="contact-type">Contact <span class="req">*</span></label>
              <select id="contact-type" :value="contactDetails.type"
                @change="onContactTypeChange($event.target.value)">
                <option value="">{{ CONTACT_METHOD_PLACEHOLDER }}</option>
                <option v-for="type in CONTACT_TYPES" :key="type.value" :value="type.value">{{ type.label }}</option>
              </select>
              <input v-if="contactDetails.type" id="contact-value" class="contact-value-input"
                v-bind="contactInputAttributes(contactDetails.type)" :value="contactDetails.value"
                :placeholder="contactInputPlaceholder" :aria-label="contactInputLabel" @input="onContactValueInput" />
              <span class="field-error" v-if="showValidation && errors.contact">{{ errors.contact }}</span>
            </div>
          </div>
        </section>

        </div>

        <!-- ============ SUBSTEP 2 of 6: Agencies, Sites & Research Focus ============ -->
        <div v-show="currentSubstep === 2" class="substep-panel" data-substep="2">
        <!-- 2. Cooperating Agency/ies -->
        <section class="form-section" ref="section_cooperating_agencies">
          <div class="section-header">
            <span class="section-number">02</span>
            <h3>Cooperating Agencies</h3>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.cooperating_agencies }">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.cooperating_agencies }">
              <label>Select all agencies that will collaborate on this research project <span class="req">*</span></label>
              <!-- The checklist is the shared backend directory: the agencies are
                   never typed in per proposal and a new one is only stored when the
                   proponent clicks Add Agency. -->
              <CooperatingAgenciesChecklist v-model:selected="proposal.cooperating_agency_ids"
                v-model:names="proposal.cooperating_agency_names" :proposal-id="proposal.proposal_id"
                :legacy-selection="proposal.cooperating_agencies" />
              <span class="field-error" v-if="showValidation && errors.cooperating_agencies">{{
                errors.cooperating_agencies }}</span>
            </div>
          </div>
        </section>

        <!-- 3. Sites of Implementation -->
        <section class="form-section" ref="section_sites">
          <div class="section-header">
            <span class="section-number">03</span>
            <h3>Sites of Implementation <span class="req">*</span></h3>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.sites }">
            <div class="table-wrapper">
              <table class="form-table">
                <thead>
                  <tr>
                    <th>#</th>
                    <th>Country <span class="req">*</span></th>
                    <th>Region <span class="req">*</span></th>
                    <th>Province <span class="req">*</span></th>
                    <th>District</th>
                    <th>Municipality <span class="req">*</span></th>
                    <th>Barangay <span class="req">*</span></th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  <template v-for="(site, index) in proposal.sites" :key="index">
                    <tr :class="{ 'has-error-row': showValidation && siteRowErrors[index] }">
                      <td class="row-num">{{ index + 1 }}</td>
                      <!-- One row reuses the section-01 cascade and PSGC data. Province is
                           required only where the loaded hierarchy has provinces; District
                           is optional and never gates the municipality. -->
                      <SiteLocationRow
                        :ref="(el) => setSiteRowRef(index, el)"
                        :site="site"
                        :site-number="index + 1"
                        @update:site="updateSite(index, $event)"
                      />
                      <td><button class="btn-icon btn-remove" @click="removeSite(index)" title="Remove">✕</button></td>
                    </tr>
                    <tr v-if="showValidation && siteRowErrors[index]" class="site-error-row">
                      <td></td>
                      <td colspan="7">
                        <span class="field-error">{{ siteRowErrors[index] }}</span>
                      </td>
                    </tr>
                  </template>
                </tbody>
              </table>
            </div>
            <p class="field-hint">
              Province is not applicable in a region without provinces. District is optional.
            </p>
            <span class="field-error" v-if="showValidation && errors.sites">{{ errors.sites }}</span>
            <button class="btn-add" @click="addSite">+ Add Site</button>
          </div>
        </section>

        <!-- 4. Type of Research -->
        <section class="form-section" ref="section_research_type">
          <div class="section-header">
            <span class="section-number">04</span>
            <h3>Type of Research <span class="req">*</span></h3>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.research_type }">
            <div class="radio-group">
              <label class="radio-card" :class="{ active: proposal.research_type === 'Basic' }">
                <input type="radio" value="Basic" v-model="proposal.research_type" />
                <div class="radio-content">
                  <span class="radio-title">Basic Research</span>
                  <span class="radio-desc">Fundamental research to expand knowledge</span>
                </div>
              </label>
              <label class="radio-card" :class="{ active: proposal.research_type === 'Applied' }">
                <input type="radio" value="Applied" v-model="proposal.research_type" />
                <div class="radio-content">
                  <span class="radio-title">Applied Research</span>
                  <span class="radio-desc">Practical application of existing knowledge</span>
                </div>
              </label>
            </div>
            <span class="field-error" v-if="showValidation && errors.research_type">{{ errors.research_type }}</span>
          </div>
        </section>

        <!-- 5. Priority Agenda. The framework heading and the agenda list are master
             data configured by an administrator (Priority Agendas page), so they are
             read from the backend - never hard-coded. -->
        <section class="form-section" ref="section_priority_agendas">
          <div class="section-header">
            <span class="section-number">05</span>
            <h3>Priority Agenda <span class="req">*</span></h3>
            <span v-if="agendaLabel" class="section-sub">{{ agendaLabel }}</span>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.priority_agendas }">
            <p v-if="agendaLoading" class="agenda-state">Loading priority agendas…</p>
            <p v-else-if="agendaError" class="agenda-state agenda-state-error">{{ agendaError }}</p>
            <p v-else-if="!agendaPrograms.length" class="agenda-state">
              No priority agenda is configured yet. Please contact the Research and Publication
              Services office.
            </p>
            <div v-else class="agenda-grid">
              <div v-for="program in agendaPrograms" :key="program.key" class="agenda-item"
                :class="{ selected: isAgendaSelected(program.key) }">
                <label class="agenda-checkbox">
                  <input type="checkbox" :checked="isAgendaSelected(program.key)"
                    @change="toggleAgenda(program.key, $event.target.checked)" />
                  <span class="checkmark"></span>
                  <span class="agenda-label">{{ program.label }}</span>
                </label>
                <div class="agenda-value" v-if="isAgendaSelected(program.key)">
                  <span class="agenda-sub">{{ program.subLabel }}:</span>
                  <input v-model="proposal.priority_agendas[program.key].value"
                    :placeholder="`Enter ${(program.subLabel || 'details').toLowerCase()}...`" />
                </div>
              </div>
            </div>

            <!-- Selections saved on this proposal whose framework is no longer offered.
                 They are kept exactly as stored (nothing is silently dropped) and are
                 still submitted, but they cannot be newly selected. -->
            <div v-if="historicalAgendas.length" class="agenda-historical">
              <p class="agenda-historical-title">Saved agendas no longer offered for new proposals</p>
              <ul>
                <li v-for="item in historicalAgendas" :key="item.key">
                  <strong>{{ item.key.toUpperCase() }}:</strong> {{ item.value || '—' }}
                </li>
              </ul>
            </div>

            <span class="field-error" v-if="showValidation && errors.priority_agendas">{{ errors.priority_agendas
              }}</span>
          </div>
        </section>

        </div>

        <!-- ================= SUBSTEP 3 of 6: Project Background ================== -->
        <div v-show="currentSubstep === 3" class="substep-panel" data-substep="3">
        <!-- 6–9: Text Sections -->
        <section class="form-section" ref="section_innovation_goals">
          <div class="section-header">
            <span class="section-number">06</span>
            <h3>Innovation Goals <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.innovation_goals }">
              <textarea v-model="proposal.innovation_goals"
                placeholder="Describe the innovation goals of this project..." rows="4"></textarea>
              <span class="field-error" v-if="showValidation && errors.innovation_goals">{{ errors.innovation_goals
                }}</span>
            </div>
          </div>
        </section>

        <section class="form-section" ref="section_sector_relevance">
          <div class="section-header">
            <span class="section-number">07</span>
            <h3>Sector Relevance <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.sector_relevance }">
              <textarea v-model="proposal.sector_relevance" placeholder="Public Health, Environment, Agriculture, etc."
                rows="4"></textarea>
              <span class="field-error" v-if="showValidation && errors.sector_relevance">{{ errors.sector_relevance
                }}</span>
            </div>
          </div>
        </section>

        <section class="form-section" ref="section_sdg">
          <div class="section-header">
            <span class="section-number">08</span>
            <h3>Sustainable Development Goals (SDG) <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.sustainable_development_goals }">
              <label>Select all applicable SDGs <span class="req">*</span></label>
              <div class="sdg-checkbox-list">
                <label v-for="goal in SDG_OPTIONS" :key="goal" class="sdg-checkbox">
                  <input type="checkbox" :value="goal" v-model="proposal.sustainable_development_goals" />
                  <span>{{ goal }}</span>
                </label>
              </div>
              <span class="field-error" v-if="showValidation && errors.sustainable_development_goals">{{
                errors.sustainable_development_goals }}</span>
            </div>
          </div>
        </section>

        <section class="form-section" ref="section_executive_summary">
          <div class="section-header">
            <span class="section-number">09</span>
            <h3>Executive Summary <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.executive_summary }">
              <textarea v-model="proposal.executive_summary" placeholder="Not to exceed 200 words" rows="5"
                class="word-limit"></textarea>
              <span class="field-error" v-if="showValidation && errors.executive_summary">{{ errors.executive_summary
                }}</span>
            </div>
            <span class="char-count">{{ proposal.executive_summary.length }}/200 words</span>
          </div>
        </section>

        <!-- 10. INTRODUCTION -->
        <section class="form-section" ref="section_introduction">
          <div class="section-header">
            <span class="section-number">10</span>
            <h3>Introduction</h3>
          </div>
          <div class="section-card">
            <div class="sub-section">
              <h4>Rationale / Significance <span class="req">*</span></h4>
              <p class="field-note">Not to exceed 300 words</p>
              <div class="form-group" :class="{ 'has-error': showValidation && errors.rationale }">
                <textarea v-model="proposal.rationale" rows="4"></textarea>
                <span class="field-error" v-if="showValidation && errors.rationale">{{ errors.rationale }}</span>
              </div>
            </div>
            <div class="sub-section">
              <h4>Scientific Basis / Theoretical Framework <span class="req">*</span></h4>
              <div class="form-group" :class="{ 'has-error': showValidation && errors.theoretical_framework }">
                <textarea v-model="proposal.theoretical_framework" rows="4"></textarea>
                <span class="field-error" v-if="showValidation && errors.theoretical_framework">{{
                  errors.theoretical_framework }}</span>
              </div>
            </div>
            <div class="sub-section">
              <h4>Objectives</h4>
              <div class="form-group" :class="{ 'has-error': showValidation && errors.general_objective }">
                <label>General Objective: <span class="req">*</span></label>
                <textarea v-model="proposal.general_objective" rows="3"></textarea>
                <span class="field-error" v-if="showValidation && errors.general_objective">{{ errors.general_objective
                  }}</span>
              </div>
              <div class="form-group" :class="{ 'has-error': showValidation && errors.specific_objectives }">
                <label>Specific Objectives: <span class="req">*</span></label>
                <textarea v-model="proposal.specific_objectives" rows="3"></textarea>
                <span class="field-error" v-if="showValidation && errors.specific_objectives">{{
                  errors.specific_objectives }}</span>
              </div>
            </div>
          </div>
        </section>

        </div>

        <!-- ================ SUBSTEP 4 of 6: Methodology & Roadmap ================= -->
        <div v-show="currentSubstep === 4" class="substep-panel" data-substep="4">
        <!-- 11. Review of Literature -->
        <section class="form-section" ref="section_review_of_literature">
          <div class="section-header">
            <span class="section-number">11</span>
            <h3>Review of Literature <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.review_of_literature }">
              <textarea v-model="proposal.review_of_literature" placeholder="Enter your review of literature..."
                rows="5"></textarea>
              <span class="field-error" v-if="showValidation && errors.review_of_literature">
                {{ errors.review_of_literature }}
              </span>
            </div>
          </div>
        </section>

        <!-- 12. Methodology -->
        <section class="form-section" ref="section_methodology">
          <div class="section-header">
            <span class="section-number">12</span>
            <h3>Methodology <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.methodology }">
              <textarea v-model="proposal.methodology" placeholder="Describe the research methodology..."
                rows="5"></textarea>
              <span class="field-error" v-if="showValidation && errors.methodology">{{ errors.methodology }}</span>
            </div>
          </div>
        </section>

        <!-- 13. Technology Roadmap -->
        <section class="form-section" ref="section_technology">
          <div class="section-header">
            <span class="section-number">13</span>
            <h3>Technology Roadmap</h3>
            <span class="section-sub">(if applicable)</span>
          </div>
          <div class="section-card">
            <!-- The technology map is uploaded as an image: the file is validated as
                 soon as it is chosen, a preview shows which image will be attached,
                 and the image is uploaded to this proposal when the form is saved. -->
            <div class="file-upload technology-map" :class="{ 'has-error': Boolean(technologyMapError) }">
              <label for="technology-map-input">{{ TECHNOLOGY_MAP_LABEL }}</label>
              <p class="field-hint">{{ TECHNOLOGY_MAP_HINT }}</p>

              <div class="upload-area" @click="chooseTechnologyMap">
                <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                  stroke-width="2">
                  <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
                  <polyline points="17 8 12 3 7 8" />
                  <line x1="12" y1="3" x2="12" y2="15" />
                </svg>
                <span>{{ technologyMapFile ? 'Replace your technology map' : 'No image selected yet' }}</span>
                <button type="button" class="btn-choose-image btn-view" @click.stop="chooseTechnologyMap">
                  Choose Image
                </button>
              </div>
              <input id="technology-map-input" ref="techFile" type="file"
                accept="image/png,image/jpeg,.png,.jpg,.jpeg" @change="onTechnologyMapChange" hidden />

              <div v-if="technologyMapFile" class="file-info">
                <span class="file-name">🖼 {{ technologyMapFile.name }}</span>
                <span class="file-size">{{ technologyMapSize }}</span>
                <span class="file-actions">
                  <button type="button" class="btn-replace-file" @click="chooseTechnologyMap">
                    Replace Image
                  </button>
                  <button type="button" class="btn-remove-file" @click="removeTechnologyMap">
                    Remove Image
                  </button>
                </span>
              </div>
              <!-- The image already attached to a reopened draft. Choosing a new image
                   replaces it; leaving the picker untouched keeps it. -->
              <div v-else-if="proposal.roadmap_file_path || proposal.roadmap_file_name" class="file-info">
                <span class="file-name">🖼 {{ proposal.roadmap_file_name || 'Technology map' }}</span>
                <span class="file-actions">
                  <button type="button" class="btn-replace-file"
                    @click="previewUploadedFile(proposal.roadmap_file_path || proposal.roadmap_file_name)">
                    View
                  </button>
                  <button type="button" class="btn-replace-file"
                    @click="downloadUploadedFile(proposal.roadmap_file_path || proposal.roadmap_file_name)">
                    Download
                  </button>
                  <button type="button" class="btn-replace-file" @click="chooseTechnologyMap">
                    Replace Image
                  </button>
                </span>
              </div>

              <figure v-if="technologyMapPreviewUrl" class="technology-map-preview">
                <img :src="technologyMapPreviewUrl"
                  :alt="`Preview of ${technologyMapFile?.name || 'the technology map'}`" />
              </figure>

              <span class="field-error" v-if="technologyMapError">{{ technologyMapError }}</span>
            </div>
          </div>
        </section>

        <!-- 14–16: Outputs, Outcomes, Impacts -->
        <section class="form-section" ref="section_expected_outputs">
          <div class="section-header">
            <span class="section-number">14</span>
            <h3>Expected Outputs (6Ps) <span class="req">*</span></h3>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.expected_outputs }">
            <div class="agenda-grid">
              <div v-for="p in sixPsList" :key="p.key" class="agenda-item"
                :class="{ selected: proposal.expected_outputs[p.key].selected }">
                <label class="agenda-checkbox">
                  <input type="checkbox" v-model="proposal.expected_outputs[p.key].selected" />
                  <span class="checkmark"></span>
                  <span class="agenda-label">{{ p.label }}</span>
                </label>
                <div class="sixp-value" v-if="proposal.expected_outputs[p.key].selected">
                  <textarea v-model="proposal.expected_outputs[p.key].value" :placeholder="p.placeholder"
                    rows="3"></textarea>
                </div>
              </div>
            </div>
            <span class="field-error" v-if="showValidation && errors.expected_outputs">{{ errors.expected_outputs
              }}</span>
          </div>
        </section>

        <section class="form-section" ref="section_potential_outcomes">
          <div class="section-header">
            <span class="section-number">15</span>
            <h3>Potential Outcomes <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.potential_outcomes }">
              <textarea v-model="proposal.potential_outcomes" placeholder="Describe potential outcomes..."
                rows="4"></textarea>
              <span class="field-error" v-if="showValidation && errors.potential_outcomes">{{ errors.potential_outcomes
                }}</span>
            </div>
          </div>
        </section>

        <section class="form-section" ref="section_impacts">
          <div class="section-header">
            <span class="section-number">16</span>
            <h3>Potential Impacts (2Is)</h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.economic_impact }">
              <label>a. Economic Impact: <span class="req">*</span></label>
              <textarea v-model="proposal.economic_impact" rows="3"></textarea>
              <span class="field-error" v-if="showValidation && errors.economic_impact">{{ errors.economic_impact
                }}</span>
            </div>
            <div class="form-group" :class="{ 'has-error': showValidation && errors.social_ethical_impact }">
              <label>b. Social / Ethical Impact: <span class="req">*</span></label>
              <textarea v-model="proposal.social_ethical_impact" rows="3"></textarea>
              <span class="field-error" v-if="showValidation && errors.social_ethical_impact">{{
                errors.social_ethical_impact }}</span>
            </div>
          </div>
        </section>

        </div>

        <!-- ============== SUBSTEP 5 of 6: Beneficiaries, GAD & Plans =============== -->
        <div v-show="currentSubstep === 5" class="substep-panel" data-substep="5">
        <!-- 17. Target Beneficiaries -->
        <section class="form-section" ref="section_target_beneficiaries">
          <div class="section-header">
            <span class="section-number">17</span>
            <h3>Target Beneficiaries <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.target_beneficiaries }">
              <textarea v-model="proposal.target_beneficiaries" placeholder="Describe the target beneficiaries..."
                rows="4"></textarea>
              <span class="field-error" v-if="showValidation && errors.target_beneficiaries">{{
                errors.target_beneficiaries }}</span>
            </div>
          </div>
        </section>

        <!-- 18. Sustainability Plan -->
        <section class="form-section" ref="section_sustainability_plan">
          <div class="section-header">
            <span class="section-number">18</span>
            <h3>Sustainability Plan <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.sustainability_plan }">
              <textarea v-model="proposal.sustainability_plan" placeholder="Describe the sustainability plan..."
                rows="4"></textarea>
              <span class="field-error" v-if="showValidation && errors.sustainability_plan">{{
                errors.sustainability_plan }}</span>
            </div>
          </div>
        </section>

        <!-- 19. GAD Score: the interactive GAD Checklist 2 (replaces the file upload) -->
        <section class="form-section" ref="section_gad_score">
          <div class="section-header">
            <span class="section-number">19</span>
            <h3>Gender and Development (GAD) Score <span class="req">*</span></h3>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.gad_checklist }">
            <GadChecklist
              v-model="proposal.gad_checklist"
              :error="showValidation ? errors.gad_checklist : ''"
            />
            <!-- A proposal created before the interactive checklist keeps its uploaded GAD
                 document; it is shown here and preserved, never required again. -->
            <p v-if="proposal.gad_score_file || proposal.gad_file_name" class="gad-legacy-file">
              Previously uploaded GAD document:
              <strong>{{ proposal.gad_score_file ? proposal.gad_score_file.name : proposal.gad_file_name }}</strong>
            </p>
          </div>
        </section>

        <!-- 20. Limitations -->
        <section class="form-section" ref="section_limitations">
          <div class="section-header">
            <span class="section-number">20</span>
            <h3>Limitations of the Project <span class="req">*</span></h3>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.limitations }">
              <textarea v-model="proposal.limitations" placeholder="Describe project limitations..."
                rows="4"></textarea>
              <span class="field-error" v-if="showValidation && errors.limitations">{{ errors.limitations }}</span>
            </div>
          </div>
        </section>

        <!-- 21. Risk Management Plan (structured table) -->
        <section class="form-section" ref="section_risks">
          <div class="section-header">
            <span class="section-number">21</span>
            <h3>Risk Management Plan <span class="req">*</span></h3>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.risk_management }">
            <RiskManagementTable v-model="proposal.risk_management" :show-validation="showValidation" />
            <!-- A proposal saved before the table existed keeps its single-text plan. It is
                 shown here (and preserved when the proposal is saved) until structured risk
                 entries are added, which then become the plan. -->
            <p v-if="legacyRiskPlan" class="risk-legacy-note">
              <strong>Saved earlier as a single-text plan.</strong> It is kept on the proposal:
              <span class="risk-legacy-text">{{ legacyRiskPlan }}</span>
            </p>
            <span class="field-error" v-if="showValidation && errors.risk_management">{{ errors.risk_management }}</span>
          </div>
        </section>

        <!-- 22. Logical Framework -->
        <section class="form-section" ref="section_logical_framework">
          <div class="section-header">
            <span class="section-number">22</span>
            <h3>Logical Framework <span class="req">*</span></h3>
            <span class="section-sub">Outcome and Output Indicators</span>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.logical_framework }">
            <div class="table-wrapper">
              <table class="form-table">
                <thead>
                  <tr>
                    <th>Outcome Indicators <span class="req">*</span></th>
                    <th>Output Indicators / Physical Target <span class="req">*</span></th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(row, index) in proposal.logical_framework" :key="index">
                    <td><input v-model="row.outcome_indicator" placeholder="e.g. Improved water quality" /></td>
                    <td><input v-model="row.output_indicator" placeholder="e.g. 5 filtration units installed" /></td>
                    <td><button class="btn-icon btn-remove"
                        @click="removeTableRow('logical_framework', index)">✕</button></td>
                  </tr>
                </tbody>
              </table>
            </div>
            <span class="field-error" v-if="showValidation && errors.logical_framework">{{ errors.logical_framework
              }}</span>
            <button class="btn-add" @click="addTableRow('logical_framework')">+ Add Row</button>
          </div>
        </section>

        </div>

        <!-- =============== SUBSTEP 6 of 6: References, Team & Budget =============== -->
        <div v-show="currentSubstep === 6" class="substep-panel" data-substep="6">
        <!-- 23. Literature Cited -->
        <section class="form-section" ref="section_literature_cited">
          <div class="section-header">
            <span class="section-number">23</span>
            <h3>Literature Cited <span class="req">*</span></h3>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.literature_cited }">
            <p class="reference-instruction">{{ REFERENCE_INSTRUCTION }}</p>

            <!-- The references added so far. Each entry keeps its APA formatting
                 (italics included) and can be edited or removed. -->
            <ul v-if="references.length" class="reference-list">
              <li v-for="(entry, index) in references" :key="entry.id" class="reference-entry">
                <div class="reference-entry-main">
                  <span class="reference-badge">{{ entryTypeLabel(entry) }}</span>
                  <span class="reference-text" v-html="entryHtml(entry)"></span>
                </div>
                <div class="reference-actions">
                  <button type="button" class="btn-replace-file" @click="editReference(index)">
                    Edit
                  </button>
                  <button type="button" class="btn-remove-file" @click="removeReference(index)">
                    Remove
                  </button>
                </div>
              </li>
            </ul>
            <p v-else class="field-note">No references added yet.</p>

            <button type="button" class="btn-add" @click="openReferenceModal">
              {{ ADD_REFERENCE_LABEL }}
            </button>

            <span class="field-error" v-if="showValidation && errors.literature_cited">{{
              errors.literature_cited }}</span>
          </div>
        </section>

        <!-- 24. Personnel -->
        <section class="form-section" ref="section_personnel">
          <div class="section-header">
            <span class="section-number">24</span>
            <h3>Personnel Requirement <span class="req">*</span></h3>
          </div>
          <div class="section-card" :class="{ 'has-error-card': showValidation && errors.personnel_requirements }">
            <div class="table-wrapper">
              <table class="form-table">
                <thead>
                  <tr>
                    <th>Position <span class="req">*</span></th>
                    <th>% Time Devoted <span class="req">*</span></th>
                    <th>Responsibilities <span class="req">*</span></th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(row, index) in proposal.personnel_requirements" :key="index">
                    <td><input v-model="row.position" placeholder="e.g. Research Assistant" /></td>
                    <!-- % Time Devoted: a number only. The % symbol is shown beside the
                         field (never typed), the value is kept between 0 and 100, and a
                         legacy "50%" is read back as 50. -->
                    <td class="percent-cell">
                      <div class="percent-field">
                        <input v-model="row.effort" type="number" min="0" max="100" step="0.01"
                          inputmode="decimal" :placeholder="TIME_DEVOTED_PLACEHOLDER"
                          :aria-label="`% Time Devoted of personnel entry ${index + 1}`"
                          @input="onTimeDevotedInput(row, $event)" />
                        <span class="percent-symbol" aria-hidden="true">%</span>
                      </div>
                      <span class="field-error" v-if="showValidation && timeDevotedErrorFor(index)">{{
                        timeDevotedErrorFor(index) }}</span>
                    </td>
                    <td><input v-model="row.responsibilities" placeholder="e.g. Data collection" /></td>
                    <td><button class="btn-icon btn-remove"
                        @click="removeTableRow('personnel_requirements', index)">✕</button></td>
                  </tr>
                </tbody>
              </table>
            </div>
            <p class="field-hint">{{ TIME_DEVOTED_HINT }}</p>
            <p class="field-hint field-hint-error" v-if="timeDevotedNotice">{{ timeDevotedNotice }}</p>
            <span class="field-error" v-if="showValidation && errors.personnel_requirements">
              {{ errors.personnel_requirements }}</span>
            <button class="btn-add" @click="addTableRow('personnel_requirements')">+ Add Row</button>
          </div>
        </section>

        <!-- 25. Budget -->
        <section class="form-section" ref="section_budget">
          <div class="section-header">
            <span class="section-number">25</span>
            <h3>Line-Item Budget Requirement</h3>
            <span class="section-sub">(optional)</span>
          </div>
          <div class="section-card">
            <!-- The official template must be followed, and it can be read in place
                 (View Line-Item Budget Template) instead of being downloaded first. -->
            <p class="budget-template-instruction">
              <strong>Instruction:</strong> {{ LINE_ITEM_BUDGET_INSTRUCTION }}
            </p>
            <ul class="budget-file-rules">
              <li>
                <strong>{{ BUDGET_FILE_FORMATS_LABEL }}</strong> {{ BUDGET_FILE_FORMATS_VALUE }}
              </li>
              <li><strong>{{ BUDGET_FILE_SIZE_LABEL }}</strong> {{ BUDGET_FILE_SIZE_VALUE }}</li>
            </ul>
            <!-- The two template actions share one row; the upload control sits on
                 its own row directly below them (see .budget-upload). -->
            <div class="budget-actions">
              <button class="btn-outline" @click="downloadBudgetFormat">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
                  <polyline points="7 10 12 15 17 10" />
                  <line x1="12" y1="15" x2="12" y2="3" />
                </svg>
                Download Budget Template
              </button>
              <button class="btn-outline btn-view" @click="showBudgetTemplate = true">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
                  <circle cx="12" cy="12" r="3" />
                </svg>
                {{ LINE_ITEM_BUDGET_TEMPLATE_BUTTON_LABEL }}
              </button>
            </div>
            <div class="budget-upload">
              <!-- The filled-out budget is validated as soon as it is chosen, so an
                   unsupported or oversized file never reaches the form; the file is
                   uploaded to this proposal when the form is saved or submitted. -->
              <div class="file-upload budget-file" :class="{ 'has-error': Boolean(budgetFileError) }">
                <div class="upload-area small" @click="chooseBudgetFile">
                  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                    <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                    <polyline points="14 2 14 8 20 8" />
                    <line x1="12" y1="18" x2="12" y2="12" />
                    <line x1="9" y1="15" x2="15" y2="15" />
                  </svg>
                  <span>{{ BUDGET_FILE_LABEL }}</span>
                </div>
                <input ref="budgetFileInput" type="file" accept=".pdf,.docx"
                  @change="onBudgetFileChange" hidden />
              </div>
              <div v-if="proposal.line_item_budget_file" class="file-info">
                <span class="file-name">📄 {{ proposal.line_item_budget_file.name }}</span>
                <span class="file-size">{{ budgetFileSize }}</span>
                <span class="file-actions">
                  <button type="button" class="btn-replace-file" @click="chooseBudgetFile">
                    Replace File
                  </button>
                  <button type="button" class="btn-remove-file" @click="removeBudgetFile">
                    Remove File
                  </button>
                </span>
              </div>
              <!-- The budget already attached to a reopened draft. It stays attached
                   until the proponent explicitly replaces it with a new selection. -->
              <div v-else-if="proposal.budget_file_path || proposal.budget_file_name" class="file-info">
                <span class="file-name">📄 {{
                  proposal.budget_file_name
                    || budgetDocumentNameFromPath(proposal.budget_file_path)
                    || 'Line-Item Budget'
                }}</span>
                <span class="file-actions">
                  <button type="button" class="btn-replace-file" @click="openStoredBudgetFile">
                    View
                  </button>
                  <button type="button" class="btn-replace-file" @click="saveStoredBudgetFile">
                    Download
                  </button>
                  <button type="button" class="btn-replace-file" @click="chooseBudgetFile">
                    Replace File
                  </button>
                </span>
              </div>
              <span class="field-error" v-if="budgetFileError">{{ budgetFileError }}</span>
              <span class="field-error" v-else-if="showValidation && errors.line_item_budget_file">{{
                errors.line_item_budget_file }}</span>
            </div>
          </div>
        </section>

        <!-- 26. Other Projects -->
        <section class="form-section" ref="section_other_projects">
          <div class="section-header">
            <span class="section-number">26</span>
            <h3>Other Ongoing Projects</h3>
            <span class="section-sub">Being handled by the Project Leader — optional</span>
          </div>
          <div class="section-card">
            <div class="form-group" :class="{ 'has-error': showValidation && errors.other_projects_number }">
              <label>Number of other projects:</label>
              <input
                v-model="proposal.other_projects_number"
                type="number"
                min="0"
                step="1"
                inputmode="numeric"
                placeholder="e.g. 2"
                class="input-short"
                @input="onOtherProjectsNumberInput"
              />
              <span class="field-error" v-if="showValidation && errors.other_projects_number">{{
                errors.other_projects_number }}</span>
            </div>
            <div class="table-wrapper">
              <table class="form-table">
                <thead>
                  <tr>
                    <th>Title</th>
                    <th>Funding Agency</th>
                    <th>Involvement</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(row, index) in proposal.other_projects" :key="index">
                    <td><input v-model="row.project_title" placeholder="Project title" /></td>
                    <td><input v-model="row.funding_agency" placeholder="e.g. DOST" /></td>
                    <td><input v-model="row.involvement" placeholder="e.g. Project Leader" /></td>
                    <td><button class="btn-icon btn-remove" @click="removeTableRow('other_projects', index)">✕</button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <button class="btn-add" @click="addTableRow('other_projects')">+ Add Project</button>
          </div>
        </section>

        <!-- 27. Other Supporting Documents -->
        <section class="form-section" ref="section_supporting_documents">
          <div class="section-header">
            <span class="section-number">27</span>
            <h3>Other Supporting Documents</h3>
            <span class="section-sub">(optional)</span>
          </div>
          <div class="section-card">
            <p class="field-note">Please refer to the next page for additional necessary documents.</p>
          </div>
        </section>
        </div>
      </div>

      <!-- FOOTER -->
      <footer class="modal-footer">
        <button class="btn-secondary" @click="close">Cancel</button>
        <div class="footer-right">
          <!-- Previous is only offered from the second page on; the first page of the
               step has nothing before it. -->
          <button v-if="!isFirstSubstep" class="btn-outline" @click="goToPreviousSubstep">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <polyline points="15 18 9 12 15 6" />
            </svg>
            Previous
          </button>
          <button class="btn-outline" @click="saveAsDraft">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M19 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11l5 5v11a2 2 0 0 1-2 2z" />
              <polyline points="17 21 17 13 7 13 7 21" />
              <polyline points="7 3 7 8 15 8" />
            </svg>
            Save as Draft
          </button>
          <!-- The last page hands over to the existing step 3 instead of advancing a
               substep further. -->
          <button class="btn-primary" @click="goToNextSubstepOrContinue">
            {{ isLastSubstep ? 'Continue to Certification & Endorsement' : 'Next' }}
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <polyline points="9 18 15 12 9 6" />
            </svg>
          </button>
        </div>
      </footer>
    </div>
  </div>

  <div v-if="showEvalCriteria" class="eval-criteria-backdrop" @click.self="showEvalCriteria = false">
    <div class="modal-container eval-criteria-modal">
      <header class="modal-header">
        <div class="header-left">
          <h2>Evaluation Criteria</h2>
        </div>
        <div class="header-actions">
          <button class="close-btn" @click="showEvalCriteria = false">✕</button>
        </div>
      </header>
      <div class="modal-body">
        <ProponentEvalCriteria />
      </div>
    </div>
  </div>

  <!-- Official Line-Item Budget template (section 25). It is shown in place so
       the proponent can follow its format without downloading the file; the
       budget upload field and the rest of the form are untouched. -->
  <LineItemBudgetTemplateModal v-if="showBudgetTemplate" @close="showBudgetTemplate = false" />

  <!-- Reference builder for section 23 (Literature Cited): generate an APA 7th
       edition reference or paste one that is already formatted. -->
  <LiteratureReferenceModal v-if="showReferenceModal" :entry="editingReference" @save="saveReference"
    @close="closeReferenceModal" />

  <ConfirmDialog v-if="dialogState.show" v-bind="dialogState" @confirm="dialogState.onConfirm"
    @cancel="dialogState.onCancel" @close="dialogState.show = false" />
</template>

<script setup>
import { reactive, ref, computed, nextTick, watch, onMounted, onBeforeUnmount } from 'vue'
import api from '@/utils/api'
// Saved attachments are downloaded / previewed through the authorized file route.
import { downloadUploadedFile, previewUploadedFile } from '@/utils/fileDownload'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import CooperatingAgenciesChecklist from '@/components/CooperatingAgenciesChecklist.vue'
import GadChecklist from '@/components/GadChecklist.vue'
import LineItemBudgetTemplateModal from '@/components/LineItemBudgetTemplateModal.vue'
import LiteratureReferenceModal from '@/components/LiteratureReferenceModal.vue'
import PersonNameHint from '@/components/PersonNameHint.vue'
import ProgramTitleSelect from '@/components/ProgramTitleSelect.vue'
import RiskManagementTable from '@/components/RiskManagementTable.vue'
import SiteLocationRow from '@/components/SiteLocationRow.vue'
import ProponentEvalCriteria from '@/views/Proponent/ProponentEvalCriteria.vue'
import { useDialog } from '@/composables/useDialog'
import { downloadProposalRecord } from '@/utils/proposalDetailsDocument'
import { budgetDocumentNameFromPath } from '@/utils/budgetDocument'
import {
  DOCUMENT_TEMPLATE_TYPE,
  fetchDocumentTemplate,
  fetchDocumentTemplateBlob,
  saveTemplateBlob,
  templateErrorMessage,
} from '@/utils/documentTemplates'
import {
  buildStandaloneHtml,
  printDocument,
  escapeHtml,
  field,
  textBlock,
  fileField,
  tableBlock,
  section,
  sdgChecklistHtml
} from '@/utils/documentExport'
import { SDG_OPTIONS, sdgToList } from '@/utils/sdg'
// Section 24: the "% Time Devoted" column accepts a number only (the % symbol is shown
// beside the field) and is normalized to a value between 0 and 100.
import {
  TIME_DEVOTED_CLAMPED_NOTICE,
  TIME_DEVOTED_HINT,
  TIME_DEVOTED_PLACEHOLDER,
  formatTimeDevoted,
  parseTimeDevoted,
  sanitizeTimeDevotedInput,
  timeDevotedPayload,
  validateTimeDevotedRows
} from '@/utils/personnelTime'
import {
  RISK_COLUMNS,
  blankRiskEntry,
  ensureRiskRows,
  isBlankText,
  isEmptyRiskEntry,
  riskEntriesFromSaved,
  riskEntriesPayload,
  validateRiskPlan
} from '@/utils/riskManagement'
import { joinAgencyNames, normalizeSelectedIds } from '@/utils/cooperatingAgencies'
import { formatPersonName } from '@/utils/personName'
import {
  GAD_ITEMS,
  GAD_RESPONSE_OPTIONS,
  emptyGadChecklist,
  formatGadScore,
  gadChecklistFromSaved,
  gadChecklistPayload,
  gadChecklistSummary,
  gadChecklistValidation,
  gadItemScore,
} from '@/utils/gadChecklist'
import { CREATE_NEW_PROGRAM_TITLE, programTitlesFromProposals } from '@/utils/programTitleOptions'
import {
  PROJECT_DURATION_OPTIONS,
  PROJECT_END_DATE_HINT,
  PROJECT_PERIOD_HINT,
  projectEndDate,
  projectEndDateError
} from '@/utils/projectDates'
import { useAddressCascade } from '@/composables/useAddressCascade'
import {
  PROPOSAL_SUBSTEPS,
  PROPOSAL_SUBSTEP_COUNT,
  clampSubstep,
  errorsOfSubstep,
  substepOfField,
  substepTitle
} from '@/utils/proposalSubsteps'
import { groupErrorsBySection, sectionNavigation } from '@/utils/proposalErrorSections'
import {
  PHILIPPINES,
  cityLabel,
  emptyAddressDetails,
  formatAddressContact,
  regionLabel,
  savedAddressDetails,
  validateAddress,
} from '@/utils/philippineLocations'
import { emptySiteLocation, siteLocationFromSaved } from '@/utils/siteLocations'
import {
  CONTACT_METHOD_PLACEHOLDER,
  CONTACT_NUMBER,
  CONTACT_TYPES,
  contactDetailsForType,
  contactInputAttributes,
  contactPlaceholder,
  contactTypeLabel,
  emptyContactDetails,
  sanitizeContactNumber,
  validateContact,
} from '@/utils/contactDetails'
import {
  TECHNOLOGY_MAP_HINT,
  TECHNOLOGY_MAP_LABEL,
  clearedTechnologyMapSelection,
  formatFileSize,
  nextTechnologyMapSelection,
  verifyTechnologyMapFile,
} from '@/utils/technologyMap'
import {
  LINE_ITEM_BUDGET_INSTRUCTION,
  LINE_ITEM_BUDGET_TEMPLATE_BUTTON_LABEL,
  LINE_ITEM_BUDGET_TEMPLATE_FALLBACK_FILE_NAME,
} from '@/utils/budgetTemplate'
import {
  BUDGET_FILE_FORMATS_LABEL,
  BUDGET_FILE_FORMATS_VALUE,
  BUDGET_FILE_LABEL,
  BUDGET_FILE_SIZE_LABEL,
  BUDGET_FILE_SIZE_VALUE,
  budgetFileSizeLabel,
  clearedBudgetFileSelection,
  nextBudgetFileSelection,
  verifyBudgetFile,
} from '@/utils/budgetFile'
// Step 1 of the workflow: the selected Call for Proposal is shown on this step.
import { callDeadlineLabel } from '@/utils/callForProposal'
// Section 05: the framework heading and the agenda list are administrator-managed
// master data read from the backend (see the Priority Agendas admin page).
import { usePriorityAgenda } from '@/composables/usePriorityAgenda'
import {
  mergeAgendaState,
} from '@/utils/priorityAgendas'
// Section 23: APA 7th edition reference builder.
import {
  ADD_REFERENCE_LABEL,
  REFERENCE_INSTRUCTION,
  entriesToJson,
  entriesToText,
  entryHtml,
  entryText,
  entryTypeLabel,
  normalizeReferenceText,
  parseReferenceEntries,
} from '@/utils/apaReferences'

const { dialogState, showAlert, showConfirm } = useDialog()

const props = defineProps({
  modelValue: Boolean,
  /**
   * The Call for Proposal selected in step 1 of the workflow. The real record (with
   * its database id) is kept by the workflow, shown here and sent with the proposal.
   */
  selectedCall: { type: Object, default: null }
})
const emit = defineEmits(['update:modelValue', 'savedraft', 'next'])

const modalBodyRef = ref(null)
const errorBannerRef = ref(null)
const showValidation = ref(false)
const showEvalCriteria = ref(false)
const showBudgetTemplate = ref(false)
const errors = reactive({})
// One message per site row, shown directly beneath that row. The same messages are
// also joined into errors.sites for the section banner.
const siteRowErrors = ref([])

const sectionRefs = {
  program_title: 'section_project_profile',
  project_title: 'section_project_profile',
  project_leader: 'section_project_profile',
  project_leader_sex: 'section_project_profile',
  duration: 'section_project_profile',
  start_date: 'section_project_profile',
  end_date: 'section_project_profile',
  department: 'section_project_profile',
  address: 'section_project_profile',
  contact: 'section_project_profile',
  cooperating_agencies: 'section_cooperating_agencies',
  sites: 'section_sites',
  research_type: 'section_research_type',
  priority_agendas: 'section_priority_agendas',
  innovation_goals: 'section_innovation_goals',
  sector_relevance: 'section_sector_relevance',
  sustainable_development_goals: 'section_sdg',
  executive_summary: 'section_executive_summary',
  rationale: 'section_introduction',
  theoretical_framework: 'section_introduction',
  general_objective: 'section_introduction',
  specific_objectives: 'section_introduction',
  review_of_literature: 'section_review_of_literature',
  methodology: 'section_methodology',
  expected_outputs: 'section_expected_outputs',
  potential_outcomes: 'section_potential_outcomes',
  economic_impact: 'section_impacts',
  social_ethical_impact: 'section_impacts',
  target_beneficiaries: 'section_target_beneficiaries',
  sustainability_plan: 'section_sustainability_plan',
  gad_score_file: 'section_gad_score',
  gad_checklist: 'section_gad_score',
  limitations: 'section_limitations',
  risk_management: 'section_risks',
  risks_assumptions: 'section_risks',
  logical_framework: 'section_logical_framework',
  literature_cited: 'section_literature_cited',
  personnel_requirements: 'section_personnel',
  line_item_budget_file: 'section_budget',
  other_projects_number: 'section_other_projects'
}

const sectionElementRefs = {}

// Selectable project durations (months) for internally funded proposals. The same list is
// what the End Date calculation uses (utils/projectDates.js).
const DURATION_OPTIONS = PROJECT_DURATION_OPTIONS

// ===== PROGRAM TITLE (optional: reuse an existing title or create a new one) =====
// A Proponent may leave this field empty, pick one of their own previously submitted
// program titles, or create a brand new one. The sentinel that marks the "create new"
// choice and the option list itself live in utils/programTitleOptions.js, shared with
// the control that renders them.
const programTitleChoice = ref('')
const existingProgramTitles = ref([])
const programTitlesLoading = ref(false)
const programTitlesError = ref('')
const newProgramTitleInput = ref(null)
// What the field held before the inline creation started, so cancelling restores it.
const programTitleBeforeCreation = ref(null)

// Loads the distinct program titles the proponent is allowed to reuse. This reuses
// the existing proposal-list endpoint (which already returns only the caller's own
// proposals) instead of a dedicated backend endpoint, so no backend change is
// required. Failures are surfaced inline and never block the form: the proponent
// can always fall back to "Create New Program Title".
const fetchExistingProgramTitles = async () => {
  programTitlesLoading.value = true
  programTitlesError.value = ''
  try {
    const res = await api.get('/api/proposals')
    // The extraction rule is shared with the Request for Endorsement form
    // (utils/programTitleOptions.js), so both forms offer exactly the same titles.
    existingProgramTitles.value = programTitlesFromProposals(res.data)
  } catch (err) {
    // A genuine API failure must never be reported as "no titles exist".
    console.error(
      'Failed to load existing program titles:',
      err?.response?.status,
      err?.response?.data || err?.message
    )
    existingProgramTitles.value = []
    programTitlesError.value = 'Unable to load existing program titles. You can still create a new one.'
  } finally {
    programTitlesLoading.value = false
  }
}

// True when the request succeeded but the proponent simply has no reusable titles
// yet. This is an empty state, not an error.
const programTitlesEmpty = computed(
  () => !programTitlesLoading.value && !programTitlesError.value && existingProgramTitles.value.length === 0
)

// Keeps the submitted value (proposal.program_title) in sync with the control.
// Switching to "Create New Program Title" clears any previously selected existing
// title so a stale value can never be submitted.
const onProgramTitleChoiceChange = () => {
  if (programTitleChoice.value === CREATE_NEW_PROGRAM_TITLE) {
    proposal.program_title = ''
  } else {
    proposal.program_title = programTitleChoice.value || ''
  }
}

/**
 * Opens the existing inline "new program title" flow (the input under the field). It
 * is reached by choosing the blue option, by double clicking the control, or from the
 * keyboard through the highlighted option. Opening it twice is harmless: the flow is
 * already showing, so the proponent keeps what they typed and only the focus moves.
 */
const startProgramTitleCreation = () => {
  if (programTitleChoice.value === CREATE_NEW_PROGRAM_TITLE) {
    newProgramTitleInput.value?.focus()
    return
  }
  programTitleBeforeCreation.value = {
    choice: programTitleChoice.value,
    title: proposal.program_title
  }
  programTitleChoice.value = CREATE_NEW_PROGRAM_TITLE
  onProgramTitleChoiceChange()
  nextTick(() => newProgramTitleInput.value?.focus())
}

/** Cancels the creation: the field goes back to what it held, nothing else changes. */
const cancelProgramTitleCreation = () => {
  programTitleChoice.value = programTitleBeforeCreation.value?.choice ?? ''
  proposal.program_title = programTitleBeforeCreation.value?.title ?? ''
  programTitleBeforeCreation.value = null
}

// Reflects an already-saved program title (draft/revision) back into the dropdown
// without losing the value when it is not (yet) part of the loaded list.
const applyProgramTitleSelection = (title) => {
  const value = typeof title === 'string' ? title.trim() : ''
  if (!value) {
    programTitleChoice.value = ''
  } else if (existingProgramTitles.value.includes(value)) {
    programTitleChoice.value = value
  } else {
    programTitleChoice.value = CREATE_NEW_PROGRAM_TITLE
  }
  proposal.program_title = value
}

const getInitialProposal = () => ({
  proposal_id: null,
  program_title: '',
  project_title: '',
  project_leader: '',
  project_leader_sex: '',
  duration: '12',
  start_date: '',
  end_date: '',
  department: '',
  address_details: emptyAddressDetails(),
  contact_details: emptyContactDetails(),
  legacy_address: '',
  other_projects_number: '',
  // Section 02: the free text a proposal saved before the checklist still carries,
  // plus the ids of the agencies selected from the shared directory and the names
  // they map to (used for the legacy text column and the printout).
  cooperating_agencies: '',
  cooperating_agency_ids: [],
  cooperating_agency_names: [],
  sites: [emptySiteLocation()],
  research_type: '',
  // Section 05: filled from the Priority Agenda master data (see resetAgendaState);
  // never a hard-coded list of programs.
  priority_agendas: {},
  innovation_goals: '',
  sector_relevance: '',
  sustainable_development_goals: [],
  executive_summary: '',
  rationale: '',
  theoretical_framework: '',
  general_objective: '',
  specific_objectives: '',
  methodology: '',
  expected_outputs: {
    publications: { selected: false, value: '' },
    patents: { selected: false, value: '' },
    products: { selected: false, value: '' },
    people_services: { selected: false, value: '' },
    partnerships: { selected: false, value: '' },
    policy: { selected: false, value: '' }
  },
  potential_outcomes: '',
  economic_impact: '',
  social_ethical_impact: '',
  target_beneficiaries: '',
  sustainability_plan: '',
  limitations: '',
  // Section 21: the structured Risk Management Plan (one row per identified risk with its
  // likelihood, impact and mitigation measure). A new proposal starts with one empty row.
  // `risks_assumptions` keeps the single-text plan of a proposal saved before the table
  // existed; it is preserved and re-sent unless structured entries are added.
  risk_management: [blankRiskEntry()],
  risks_assumptions: '',
  review_of_literature: '',
  // Section 11: the display name of a document attached to a proposal saved before
  // "Review of Literature" became a text field. It is restored and preserved, never
  // required again.
  review_file_name: '',
  technology_roadmap_file: null,
  // Name / stored path of the technology map already attached to the proposal (set by
  // the upload, so the printout and a later save keep describing the same image).
  roadmap_file_name: '',
  roadmap_file_path: '',
  gad_score_file: null,
  // Section 19: the name of a GAD document attached to an older proposal (kept, so a save
  // never clears it) and the interactive GAD Checklist 2 (responses + comments).
  gad_file_name: '',
  gad_checklist: emptyGadChecklist(),
  // True once the checklist came from (or was saved to) the proposal. A reopened draft
  // can therefore tell "never started" from "every answer was explicitly cleared", so
  // clearing the last answer clears the score instead of silently keeping the old one.
  gad_checklist_saved: false,
  line_item_budget_file: null,
  // Name / stored path of the Line-Item Budget already attached to the proposal (set
  // by the upload, so a later save keeps describing the same file).
  budget_file_name: '',
  budget_file_path: '',
  // Step 1 of the workflow: the Call for Proposal this proposal is being prepared
  // for. The id is the real announcement id the backend stores on the proposal.
  proposal_announcement_id: null,
  proposal_announcement_name: '',
  // Section 23: the structured reference entries behind the literature cited list.
  literature_json: '',
  supporting_documents: [],
  logical_framework: [{ outcome_indicator: '', output_indicator: '' }],
  literature_cited: '',
  personnel_requirements: [{ position: '', effort: '', responsibilities: '' }],
  other_projects: [{ project_title: '', funding_agency: '', involvement: '' }]
})

const proposal = reactive(getInitialProposal())

/* ===== PRIORITY AGENDA (section 05) =====
   The framework heading and the agenda checkboxes come from the Priority Agenda master
   data an administrator maintains on the Priority Agendas page. Nothing here is
   hard-coded: activating another framework (its name, coverage period and agenda list)
   changes this section without any source change. A failed load shows an error and never
   falls back to a built-in list. */
const {
  agendaPrograms,
  agendaLabel,
  loading: agendaLoading,
  error: agendaError,
  load: loadAgendaConfig,
} = usePriorityAgenda()

/** True while the agenda of this key is checked (false when it is not rendered at all). */
const isAgendaSelected = (key) => Boolean(proposal.priority_agendas?.[key]?.selected)

/** Checks / unchecks one agenda, creating its entry when it is missing. */
const toggleAgenda = (key, checked) => {
  if (!proposal.priority_agendas[key]) {
    proposal.priority_agendas[key] = { selected: false, value: '' }
  }
  proposal.priority_agendas[key].selected = Boolean(checked)
}

/**
 * The selections saved on this proposal whose framework is no longer offered. They stay
 * in the submitted payload (so history is never silently rewritten) but are shown
 * read-only, because an inactive agenda must not be selectable for a new submission.
 */
const historicalAgendas = computed(() => {
  const activeKeys = new Set(agendaPrograms.value.map((program) => program.key))
  return Object.entries(proposal.priority_agendas || {})
    .filter(([key]) => !activeKeys.has(key))
    .map(([key, value]) => ({ key, value: value?.value || '' }))
})

/** Rebuilds the agenda state from the active configuration, keeping saved selections. */
const resetAgendaState = (savedRows) => {
  proposal.priority_agendas = mergeAgendaState(agendaPrograms.value, savedRows)
}

// When the master data arrives (or is refreshed) after the form was opened, the state is
// re-merged so every configured agenda has an entry while the current selection is kept.
watch(agendaPrograms, () => {
  resetAgendaState({ ...proposal.priority_agendas })
})

/* ===== END DATE (section 01) =====
   The End Date is not chosen by the proponent: it is calculated by adding the selected
   duration to the start date (October 2026 + 12 months = October 2027), keeping the day of
   the month and using the last valid day when the target month is shorter. The rule lives in
   utils/projectDates.js and is enforced again by the backend (ProposalService), so the form
   and the server always agree. */
const calculatedEndDate = computed(() => projectEndDate(proposal.start_date, proposal.duration))

/** Helper text of the End Date field: why it is still empty, or that it is calculated. */
const endDateMessage = computed(() =>
  calculatedEndDate.value ? PROJECT_END_DATE_HINT : PROJECT_PERIOD_HINT
)

// The field is derived state: a new start date or duration recalculates it, and a value that
// does not match the calculation - a manually edited field, or a value saved before this rule
// existed - is replaced by the calculated one, so the End Date can never disagree with the
// duration. The field itself is read-only; this keeps the rule true even for a modified
// client. `immediate` also normalizes the value of a proposal that was just loaded.
watch(
  [() => proposal.start_date, () => proposal.duration, () => proposal.end_date],
  () => {
    const calculated = projectEndDate(proposal.start_date, proposal.duration)
    if (proposal.end_date !== calculated) proposal.end_date = calculated
  },
  { immediate: true }
)

// The selected Call for Proposal is part of the proposal state, so it travels with
// the form data through every step (and into the saved / submitted payload) without
// changing any existing field of this form.
watch(
  () => props.selectedCall,
  (call) => {
    proposal.proposal_announcement_id = call?.id ?? null
    proposal.proposal_announcement_name = call?.name || ''
  },
  { immediate: true }
)

/** The selected call's title, shown in the banner above the form. */
const selectedCallName = computed(
  () => props.selectedCall?.name || proposal.proposal_announcement_name || ''
)

/** The selected call's real saved deadline, shown in the same banner. */
const selectedCallDeadline = computed(() =>
  props.selectedCall ? callDeadlineLabel(props.selectedCall) : ''
)

// ===== LITERATURE CITED (section 23) =====
// The references live as a list of entries (what the builder produces). The list is
// mirrored into the proposal state twice: as plain text - the canonical value the API
// stores and every other screen shows - and as the structured entries, so italics and
// "Edit" still work after a save, a step change or a reload.
const references = ref([])
const showReferenceModal = ref(false)
const editingReference = ref(null)
const editingReferenceIndex = ref(-1)

/** Keeps the proposal state in sync with the entry list. */
const syncReferences = () => {
  proposal.literature_cited = entriesToText(references.value)
  proposal.literature_json = entriesToJson(references.value)
}

const openReferenceModal = () => {
  editingReference.value = null
  editingReferenceIndex.value = -1
  showReferenceModal.value = true
}

const editReference = (index) => {
  editingReference.value = references.value[index] || null
  editingReferenceIndex.value = index
  showReferenceModal.value = true
}

const closeReferenceModal = () => {
  showReferenceModal.value = false
  editingReference.value = null
  editingReferenceIndex.value = -1
}

/** Adds (or updates) a reference; an identical one is never added twice. */
const saveReference = async (entry) => {
  const text = entryText(entry)
  if (!text) return

  const isDuplicate = references.value.some(
    (existing, index) =>
      index !== editingReferenceIndex.value &&
      normalizeReferenceText(entryText(existing)) === normalizeReferenceText(text),
  )
  if (isDuplicate) {
    await showAlert('That reference is already in your literature cited list.', {
      type: 'warning',
      title: 'Duplicate Reference'
    })
    return
  }

  if (editingReferenceIndex.value >= 0) {
    references.value.splice(editingReferenceIndex.value, 1, entry)
  } else {
    references.value.push(entry)
  }
  syncReferences()
  closeReferenceModal()
}

/** Removes a reference, after the proponent confirms it. */
const removeReference = async (index) => {
  const entry = references.value[index]
  if (!entry) return
  const confirmed = await showConfirm('Remove this reference from the literature cited?', {
    type: 'warning',
    title: 'Remove Reference',
    confirmText: 'Remove'
  })
  if (!confirmed) return
  references.value.splice(index, 1)
  syncReferences()
}

// "Address *" and "Contact *" replace the old combined "Address / Contact"
// field. The address is a cascading Philippine location selection (with manual
// entry for any other country) and the contact is a type + value pair; both are
// kept in the proposal state so they travel with the rest of the form.
const addressDetails = computed({
  get: () => proposal.address_details,
  set: (value) => { proposal.address_details = value }
})
const contactDetails = computed({
  get: () => proposal.contact_details,
  set: (value) => { proposal.contact_details = value }
})
// Section 01 no longer asks for a District, so the municipality / city of a
// districted region (NCR) is chosen from the region instead of waiting for a
// district. Section 03 keeps the district-driven cascade.
const addressCascade = useAddressCascade(addressDetails, { districtRequired: false })

/** Accessible name of the value input (its visible label is the heading above). */
const contactInputLabel = computed(() => contactTypeLabel(contactDetails.value.type))
const contactInputPlaceholder = computed(() => contactPlaceholder(contactDetails.value.type))
const contactIsNumber = computed(() => contactDetails.value.type === CONTACT_NUMBER)

// A new contact method starts empty: a phone number is not an email address, and
// the input type and validation change with the method, so the value typed for
// the previous one is dropped instead of being submitted as the wrong contact.
const onContactTypeChange = (type) => {
  contactDetails.value = contactDetailsForType(type)
}

// Contact numbers only accept characters a number can contain (letters and the
// like are dropped as they are typed); email addresses are validated instead.
const onContactValueInput = (event) => {
  const raw = event.target.value
  const value = contactIsNumber.value ? sanitizeContactNumber(raw) : raw
  contactDetails.value = { ...contactDetails.value, value }
  if (value !== raw) event.target.value = value
}

/**
 * Maps the address / contact saved on a proposal back into the form.
 *
 * Proposals saved before the split only carry the combined `address` text. That
 * text is never dropped: it is shown above the new fields (proposal.legacy_address)
 * so the proponent can transfer it, while the structured columns simply start
 * empty.
 *
 * The Address section is Philippine-only, so the country of a loaded record is the
 * Philippines (see `savedAddressDetails`): a record that carries address parts but
 * no country is completed with it instead of losing the rest of the address, and
 * only a record that stored a foreign country together with its own parts keeps
 * that country, so opening an old draft never erases an address.
 */
const applySavedAddressAndContact = (data) => {
  const saved = {
    country: data.addressCountry || '',
    region: data.addressRegion || '',
    province: data.addressProvince || '',
    district: data.addressDistrict || '',
    municipality: data.addressMunicipality || '',
    barangay: data.addressBarangay || ''
  }
  const hasStructured = Object.values(saved).some((value) => String(value ?? '').trim() !== '')
  proposal.address_details = hasStructured ? savedAddressDetails(saved) : emptyAddressDetails()
  proposal.legacy_address = hasStructured ? '' : (data.address || '')
  proposal.contact_details = { type: data.contactType || '', value: data.contactValue || '' }
}

const resetForm = () => {
  const initial = getInitialProposal()
  Object.keys(initial).forEach(key => {
    proposal[key] = initial[key]
  })
  // Section 05: the agenda state is rebuilt from the active configuration (nothing is
  // selected on a brand-new proposal).
  resetAgendaState([])
  showValidation.value = false
  Object.keys(errors).forEach(key => delete errors[key])
  siteRowErrors.value = []
  programTitleChoice.value = ''
  programTitleBeforeCreation.value = null
  budgetFileError.value = ''
  // The guided form starts again on its first page.
  currentSubstep.value = 1
  // Section 23: the reference list is part of the form state that is reset.
  references.value = []
  showReferenceModal.value = false
  editingReference.value = null
  editingReferenceIndex.value = -1
}

const loadProposal = (data) => {
  // Map backend DTO fields to form fields
  proposal.proposal_id = data.id || null
  applyProgramTitleSelection(data.programTitle)
  proposal.project_title = data.projectTitle || ''
  proposal.project_leader = data.projectLeader || ''
  proposal.project_leader_sex = data.projectLeaderSex || ''
  // Preserve the proposal's saved duration (12, 24 or 36 months).
  proposal.duration = DURATION_OPTIONS.includes(String(data.duration)) ? String(data.duration) : '12'
  proposal.start_date = data.startDate || ''
  // A saved End Date is kept only while it is the date the duration produces; the derived
  // End Date rule recalculates it otherwise (see the END DATE block above).
  proposal.end_date = data.endDate || ''
  proposal.department = data.college || ''
  applySavedAddressAndContact(data)
  // Section 02: the free text of a proposal saved before the checklist is kept (the
  // checklist shows it until the agencies are selected); the saved selection itself
  // is restored by the checklist from the proposal's own endpoint.
  proposal.cooperating_agencies = data.cooperatingAgencies || ''
  proposal.cooperating_agency_ids = []
  proposal.cooperating_agency_names = []
  proposal.research_type = data.researchType || ''
  proposal.innovation_goals = data.innovationGoals || ''
  proposal.sector_relevance = data.sectorRelevance || ''
  proposal.sustainable_development_goals = sdgToList(data.sdg)
  proposal.executive_summary = data.executiveSummary || ''
  proposal.rationale = data.rationale || ''
  proposal.theoretical_framework = data.framework || ''
  proposal.general_objective = data.objectivesGeneral || ''
  proposal.specific_objectives = data.objectivesSpecific || ''
  proposal.methodology = data.methodology || ''
  proposal.expected_outputs = parseSixPs(data.outputs)
  proposal.review_of_literature = data.review || ''
  // The legacy Review of Literature document is restored (not demanded): the section
  // itself is the text above.
  proposal.review_file_name = data.reviewFileName || ''
  proposal.limitations = data.limitationsText || ''
  proposal.potential_outcomes = data.outcomes || ''
  proposal.economic_impact = data.impactEconomic || ''
  proposal.social_ethical_impact = data.impactSocial || ''
  proposal.target_beneficiaries = data.beneficiaries || ''
  proposal.sustainability_plan = data.sustainability || ''
  // Section 21: the structured risk entries of the plan (empty for a proposal saved
  // before the table existed), plus the single-text plan such a proposal keeps.
  proposal.risk_management = ensureRiskRows(riskEntriesFromSaved(data.riskManagement))
  proposal.risks_assumptions = data.risks || ''
  proposal.other_projects_number = data.otherProjectsNumber || ''
  // Section 19: the interactive GAD Checklist 2. A legacy proposal keeps the stored name of
  // its uploaded GAD document; an existing checklist is restored exactly as it was saved.
  proposal.gad_file_name = data.gadFileName || ''
  proposal.gad_checklist = gadChecklistFromSaved(data.gadChecklist)
  proposal.gad_checklist_saved = Boolean(data.gadChecklist)
  // Section 23: the references are restored from the stored plain text and, when the
  // proposal was built with the reference builder, from the structured entries too
  // (which is what keeps the italics and "Edit" working).
  proposal.literature_cited = data.referencesText || ''
  proposal.literature_json = data.referencesJson || ''
  references.value = parseReferenceEntries(proposal.literature_json, proposal.literature_cited)
  // Section 25: the name / path of the Line-Item Budget already attached to this
  // proposal. Only the reference is restored - the file itself stays on the server
  // until the proponent uploads a replacement.
  proposal.budget_file_name = data.beneficiariesFileName || ''
  proposal.budget_file_path = data.beneficiariesFilePath || ''
  // Section 13: the Technology Map already attached to this proposal, restored so the
  // reopened draft shows it (View / Download) instead of claiming no image was chosen.
  proposal.roadmap_file_name = data.roadmapFileName || ''
  proposal.roadmap_file_path = data.roadmapFilePath || ''

  // Map sites. A saved site with no country becomes a Philippine one, so an older
  // draft stays editable through the same cascade the new rows use.
  if (data.sites && data.sites.length > 0) {
    proposal.sites = data.sites.map((site) => siteLocationFromSaved(site))
  }

  // Map priority agendas (section 05). The active configuration is merged with the
  // proposal's own rows, so an agenda saved under an older framework is preserved even
  // when it is no longer offered.
  resetAgendaState(data.priorityAgendas)

  // Map logical framework
  if (data.logFrames && data.logFrames.length > 0) {
    proposal.logical_framework = data.logFrames.map(lf => ({
      outcome_indicator: lf.outcome || '',
      output_indicator: lf.output || ''
    }))
  }

  // Map personnel
  if (data.personnel && data.personnel.length > 0) {
    proposal.personnel_requirements = data.personnel.map(p => ({
      position: p.position || '',
      // The API returns the entity field name (timeDevoted), not "time".
      effort: parseTimeDevoted(p.timeDevoted),
      responsibilities: p.responsibilities || ''
    }))
  }

  // Map other projects
  if (data.otherProjects && data.otherProjects.length > 0) {
    proposal.other_projects = data.otherProjects.map(op => ({
      project_title: op.title || '',
      funding_agency: op.agency || '',
      involvement: op.involvement || ''
    }))
  }

  showValidation.value = false
  Object.keys(errors).forEach(key => delete errors[key])
  siteRowErrors.value = []
}

defineExpose({
  resetForm,
  loadProposal,
  /**
   * The current details (including files still pending upload) for the workflow owner.
   * Saving from another step merges this snapshot, so a jump to Review & Submit can
   * never save an empty logical framework / personnel / sites in place of what was typed.
   */
  getFormData: () => ({ ...proposal }),
  /** Opens this step with every incomplete section listed (used by Review & Submit). */
  showIncompleteSections,
})

/**
 * The single-text plan of a proposal that predates the table, shown for reference
 * while no structured entry has been started. As soon as the proponent fills the
 * table in, the structured entries are the plan and the note disappears.
 */
const legacyRiskPlan = computed(() => {
  const rows = Array.isArray(proposal.risk_management) ? proposal.risk_management : []
  if (rows.some((row) => !isEmptyRiskEntry(row))) return ''
  return isBlankText(proposal.risks_assumptions) ? '' : proposal.risks_assumptions
})

/** Section 21: the printable rows of the structured plan. */
const riskManagementRows = computed(() =>
  riskEntriesPayload(proposal.risk_management).map((row) =>
    RISK_COLUMNS.map((column) => row[column.key])
  )
)

const sixPsList = [
  { key: 'publications', label: 'Publications', placeholder: 'Describe the expected publication/output...' },
  { key: 'patents', label: 'Patents/IP', placeholder: 'Describe the expected patent or intellectual property...' },
  { key: 'products', label: 'Products', placeholder: 'Describe the expected product...' },
  { key: 'people_services', label: 'People Services', placeholder: 'Describe the expected people service...' },
  { key: 'partnerships', label: 'Partnerships', placeholder: 'Describe the expected partnership...' },
  { key: 'policy', label: 'Policy', placeholder: 'Describe the expected policy output...' },
]

const serializeSixPs = (expectedOutputs) => {
  const lines = []
  sixPsList.forEach((p) => {
    const item = expectedOutputs && expectedOutputs[p.key]
    if (item && item.selected && item.value && item.value.trim() !== '') {
      lines.push(`${p.label}: ${item.value.trim()}`)
    }
  })
  return lines.join('\n')
}

const parseSixPs = (raw) => {
  const result = {}
  sixPsList.forEach((p) => { result[p.key] = { selected: false, value: '' } })
  if (!raw || typeof raw !== 'string' || raw.trim() === '') return result

  const lines = raw.split(/\r?\n/)
  let currentKey = null
  lines.forEach((line) => {
    const found = sixPsList.find((p) => line.startsWith(p.label + ':'))
    if (found) {
      currentKey = found.key
      result[currentKey].selected = true
      result[currentKey].value = line.slice(found.label.length + 1).trim()
    } else if (currentKey && line.trim() !== '') {
      result[currentKey].value += (result[currentKey].value ? '\n' : '') + line.trim()
    }
  })
  return result
}

const close = () => emit('update:modelValue', false)

// The site row components expose their hierarchy-aware `validate()`; the parent
// calls one per row so a level the data says does not apply is not reported.
const siteRowRefs = []
const setSiteRowRef = (index, instance) => {
  // A removed row reports null. Clearing the slot keeps a later add/remove from
  // validating a stale component against the wrong site's data.
  if (instance) siteRowRefs[index] = instance
  else delete siteRowRefs[index]
}
const updateSite = (index, site) => {
  // Array index assignment is reactive in Vue 3, so the row receives the new object
  // (with the dependent selections already cleared by the cascade).
  proposal.sites[index] = site
}

const addSite = () => proposal.sites.push(emptySiteLocation())
const removeSite = (index) => {
  proposal.sites.splice(index, 1)
  siteRowRefs.splice(index, 1)
  siteRowErrors.value.splice(index, 1)
}

const addTableRow = (key) => {
  const templates = {
    logical_framework: { outcome_indicator: '', output_indicator: '' },
    personnel_requirements: { position: '', effort: '', responsibilities: '' },
    other_projects: { project_title: '', funding_agency: '', involvement: '' }
  }
  proposal[key].push(templates[key] || {})
}

const removeTableRow = (key, index) => proposal[key].splice(index, 1)

/* ===== SECTION 24: "% TIME DEVOTED" =====
   The proponent types a number only; the % symbol is shown beside the field. Every
   keystroke is sanitized, so letters, a typed "%" and a minus sign are dropped and a
   value above 100 is capped at 100 (with a note saying why). */
const timeDevotedNotice = ref('')

const onTimeDevotedInput = (row, event) => {
  const { value, clamped } = sanitizeTimeDevotedInput(event.target.value)
  row.effort = value
  // The DOM value is corrected too, so what the field shows is what is stored.
  if (event.target.value !== value) event.target.value = value
  timeDevotedNotice.value = clamped ? TIME_DEVOTED_CLAMPED_NOTICE : ''
}

/** Row-level messages of the % Time Devoted column (index -> message). */
const timeDevotedErrors = computed(() => validateTimeDevotedRows(proposal.personnel_requirements).rowErrors)

const timeDevotedErrorFor = (index) => timeDevotedErrors.value[index] || ''

// "Number of other projects" is a count. A type="number" input already refuses
// letters, but browsers still accept "e", "+", "-" and "." in one, so anything
// that is not a digit is dropped here: the form state - and therefore the
// submitted payload - always holds a whole, non-negative number, or is empty.
const onOtherProjectsNumberInput = (event) => {
  const digits = String(event.target.value || '').replace(/[^\d]/g, '')
  event.target.value = digits
  proposal.other_projects_number = digits
}

const handleFileUpload = (type, event) => {
  const file = event.target.files[0]
  if (!file) return
  // The Line-Item Budget (section 25) and the Technology Map (section 13) have
  // their own validated upload handlers - onBudgetFileChange / onTechnologyMapChange -
  // so this generic one is left for the remaining fields.
  const map = {
    gad: 'gad_score_file'
  }
  if (map[type]) proposal[map[type]] = file
  else if (type === 'supporting') proposal.supporting_documents.push(file)
}

// ===== TECHNOLOGY MAP (section 13) =====
// The technology map is uploaded as an image (PNG or JPEG, at most 10 MB). The file
// is validated the moment it is chosen - size, type and the real image signature - so
// an unsupported file never reaches the form, a preview lets the proponent verify the
// right image, and the image is uploaded to the proposal right after the proposal has
// been saved, so it is attached to the correct record.
const techFile = ref(null)
const technologyMapError = ref('')
const technologyMapPreviewUrl = ref('')

/** The image chosen on this form (a saved file name is not a file). */
const technologyMapFile = computed(() => {
  const file = proposal.technology_roadmap_file
  return file && typeof file.slice === 'function' && typeof file.size === 'number' ? file : null
})

/** The chosen file's size, shown next to its name. */
const technologyMapSize = computed(() => formatFileSize(technologyMapFile.value?.size))

const releaseTechnologyMapPreview = () => {
  if (technologyMapPreviewUrl.value) {
    URL.revokeObjectURL(technologyMapPreviewUrl.value)
    technologyMapPreviewUrl.value = ''
  }
}

/** Previews the chosen image so the proponent can verify the correct file. */
const showTechnologyMapPreview = (file) => {
  releaseTechnologyMapPreview()
  technologyMapPreviewUrl.value = URL.createObjectURL(file)
}

const chooseTechnologyMap = () => techFile.value?.click()

const onTechnologyMapChange = async (event) => {
  const input = event.target
  const file = input?.files?.[0]
  // Clear the input so choosing the same file again still fires a change event.
  if (input) input.value = ''
  if (!file) return

  const result = await verifyTechnologyMapFile(file)
  // A valid image replaces the previous selection and clears the error; an invalid
  // one is never accepted, so the previous selection stays and only the reason is
  // reported under the field.
  const next = nextTechnologyMapSelection(technologyMapFile.value, result, file)
  technologyMapError.value = next.error
  if (next.file !== file) return

  proposal.technology_roadmap_file = file
  showTechnologyMapPreview(file)
}

const removeTechnologyMap = () => {
  const next = clearedTechnologyMapSelection()
  proposal.technology_roadmap_file = next.file
  technologyMapError.value = next.error
  releaseTechnologyMapPreview()
}

onBeforeUnmount(releaseTechnologyMapPreview)

// ===== LINE-ITEM BUDGET FILE (section 25) =====
// The proponent uploads the filled-out line-item budget instead of entering the
// budget details into the form. The file is validated the moment it is chosen -
// size, format and the real file signature - so an unsupported file never reaches
// the form, and it is uploaded to the proposal right after the proposal has been
// saved, so it is attached to the correct record.
const budgetFileInput = ref(null)
const budgetFileError = ref('')

/** The chosen file, if any (a saved file name is not a file). */
const budgetFileToUpload = computed(() => {
  const file = proposal.line_item_budget_file
  return file && typeof file.slice === 'function' && typeof file.size === 'number' ? file : null
})

/** The chosen file's size, shown next to its name. */
const budgetFileSize = computed(() => budgetFileSizeLabel(budgetFileToUpload.value?.size))

const chooseBudgetFile = () => budgetFileInput.value?.click()

const onBudgetFileChange = async (event) => {
  const input = event.target
  const file = input?.files?.[0]
  // Clear the input so choosing the same file again still fires a change event.
  if (input) input.value = ''
  if (!file) return

  const result = await verifyBudgetFile(file)
  // A valid file replaces the previous selection and clears the error; an invalid
  // one is never accepted, so the previous selection stays and only the reason is
  // reported under the field.
  const next = nextBudgetFileSelection(proposal.line_item_budget_file, result, file)
  proposal.line_item_budget_file = next.file
  budgetFileError.value = next.error
}

const removeBudgetFile = () => {
  const next = clearedBudgetFileSelection()
  proposal.line_item_budget_file = next.file
  budgetFileError.value = next.error
  if (budgetFileInput.value) budgetFileInput.value.value = ''
}

/** The stored budget reference (a path; a legacy record may carry only a name). */
const storedBudgetPath = () => proposal.budget_file_path || proposal.budget_file_name

/** Report a failed retrieval instead of leaving a listed document silently unusable. */
const reportBudgetRetrievalError = async (err) => {
  const status = err?.response?.status
  const detail = status === 404
    ? 'The stored Line-Item Budget file could not be found on the server.'
    : err?.message || 'The Line-Item Budget file could not be retrieved.'
  await showAlert(detail, { type: 'error', title: 'Budget File Not Retrieved' })
}

const openStoredBudgetFile = async () => {
  try {
    await previewUploadedFile(storedBudgetPath())
  } catch (err) {
    await reportBudgetRetrievalError(err)
  }
}

const saveStoredBudgetFile = async () => {
  try {
    await downloadUploadedFile(storedBudgetPath())
  } catch (err) {
    await reportBudgetRetrievalError(err)
  }
}

/**
 * This page holds its own draft (snake_case) shape, so map it onto the field
 * names the official form renderer expects. Nothing is invented: any key with
 * no draft counterpart is simply left blank on the form.
 */
const toOfficialProposal = () => {
  const d = proposal
  const fileName = (file) => (file && file.name ? file.name : file ? String(file) : '')
  const agendas = Object.entries(d.priority_agendas || {}).map(([agendaKey, v]) => ({
    agendaKey,
    selected: Boolean(v && v.selected),
    value: (v && v.value) || ''
  }))
  // Section 05: the display names of the agendas come from the loaded master data, so
  // the printout never uses a hard-coded program name or coverage period.
  const agendaLabels = Object.fromEntries(
    agendaPrograms.value.map((program) => [
      program.key,
      { name: program.label, subLabel: program.subLabel }
    ])
  )
  const outputs = Object.values(d.expected_outputs || {})
    .map((o) => (o && o.value ? o.value : ''))
    .filter(Boolean)
    .join('\n')
  return {
    programTitle: d.program_title,
    projectTitle: d.project_title,
    projectLeader: d.project_leader,
    projectLeaderSex: d.project_leader_sex,
    duration: d.duration,
    startDate: d.start_date,
    endDate: d.end_date,
    college: d.department,
    // The official form still has a single "Address / Contact" line: it is fed
    // the combined value of the two new sections.
    address: formatAddressContact(d.address_details, d.contact_details),
    cooperatingAgencies: joinAgencyNames(d.cooperating_agency_names) || d.cooperating_agencies,
    sites: d.sites,
    researchType: d.research_type,
    priorityAgendas: agendas,
    // Section 05 display metadata for the printout (resolved from the master data).
    agendaLabels,
    agendaFrameworkLabel: agendaLabel.value,
    innovationGoals: d.innovation_goals,
    sectorRelevance: d.sector_relevance,
    sdg: d.sustainable_development_goals,
    executiveSummary: d.executive_summary,
    rationale: d.rationale,
    framework: d.theoretical_framework,
    objectivesGeneral: d.general_objective,
    objectivesSpecific: d.specific_objectives,
    review: d.review_of_literature,
    methodology: d.methodology,
    outputs,
    outcomes: d.potential_outcomes,
    impactEconomic: d.economic_impact,
    impactSocial: d.social_ethical_impact,
    beneficiaries: d.target_beneficiaries,
    sustainability: d.sustainability_plan,
    limitationsText: d.limitations,
    risks: d.risks_assumptions,
    // Section 21: the structured Risk Management Plan of the official form. The legacy
    // text above is still sent (the backend derives it from these entries when they
    // exist, and keeps it as it is when they do not).
    riskManagement: riskEntriesPayload(d.risk_management),
    referencesText: d.literature_cited || '',
    // Section 23: the structured entries behind the list (italics + editing). Sent
    // together with the plain text; the backend stores both.
    referencesJson: d.literature_json || '',
    logFrames: (d.logical_framework || []).map((r) => ({
      outcome: r.outcome_indicator,
      output: r.output_indicator
    })),
    personnel: (d.personnel_requirements || []).map((r) => ({
      position: r.position,
      timeDevoted: timeDevotedPayload(r.effort),
      responsibilities: r.responsibilities
    })),
    otherProjectsNumber: d.other_projects_number,
    otherProjects: (d.other_projects || []).map((r) => ({
      title: r.project_title,
      agency: r.funding_agency,
      involvement: r.involvement
    })),
    roadmapFileName: fileName(d.technology_roadmap_file) || d.roadmap_file_name || '',
    // Section 19: keep the name of a legacy uploaded GAD document (a save never clears it)
    // and send the interactive GAD Checklist 2 (responses + comments + derived total).
    gadFileName: fileName(d.gad_score_file) || d.gad_file_name || '',
    gadChecklist: gadChecklistPayload(d.gad_checklist),
    // Section 25: the Line-Item Budget document. The stored name (set by the upload)
    // wins, so a re-save never overwrites it with a local file name. `budgetFileName` is
    // the field the official form renders; `beneficiariesFileName` is kept because the
    // backend stores the budget document in the beneficiaries_* columns.
    budgetFileName: d.budget_file_name || fileName(d.line_item_budget_file),
    beneficiariesFileName: d.budget_file_name || fileName(d.line_item_budget_file),
    // The stored path lets the generator name a draft whose display name was lost by an
    // old save (the file is still attached), instead of printing the empty state.
    budgetFilePath: d.budget_file_path || '',
    beneficiariesFilePath: d.budget_file_path || '',
    supportingDocuments: [
      fileName(d.line_item_budget_file),
      ...(d.supporting_documents || []).map(fileName)
    ].filter(Boolean)
  }
}

const downloadForm = async () => {
  try {
    // The form may still be unsaved, so the in-memory values are printed exactly as
    // typed - through the same shared document used by the reviewing offices.
    await downloadProposalRecord({ proposal: toOfficialProposal() })
  } catch (err) {
    console.error('Preparing the proposal document failed:', err)
    await showAlert('The proposal document could not be prepared. Please try again.', {
      type: 'error',
      title: 'Download Failed',
    })
  }
}

const proposalDocumentBody = () => {
  return [...proposalSectionsA(), ...proposalSectionsB()].join('')
}

const proposalSectionsA = () => {
  const p = proposal

  const researchTypeLabel =
    p.research_type === 'Basic'
      ? 'Basic Research'
      : p.research_type === 'Applied'
        ? 'Applied Research'
        : p.research_type

  // Section 05: the labels come from the loaded master data (a saved agenda whose
  // framework is no longer offered falls back to its stable key).
  const agendaBody = Object.entries(p.priority_agendas || {})
    .filter(([, item]) => item && item.selected)
    .map(([key, item]) => {
      const program = agendaPrograms.value.find((entry) => entry.key === key)
      const label = program
        ? (program.subLabel ? `${program.label} (${program.subLabel})` : program.label)
        : key.toUpperCase()
      return field(label, item.value || '')
    })
    .join('')

  const sixPsBody = sixPsList
    .filter((ps) => p.expected_outputs && p.expected_outputs[ps.key] && p.expected_outputs[ps.key].selected)
    .map((ps) => field(ps.label, p.expected_outputs[ps.key].value || ''))
    .join('')

  const sitesRows = (p.sites || []).map((s) => [
    s.country,
    s.region,
    s.province,
    s.district,
    s.municipality,
    s.barangay
  ])

  return [
    section({
      number: '01',
      title: 'Project Profile',
      body: `<div class="row">
          ${field('Program Title', p.program_title)}
          ${field('Project Title', p.project_title)}
          ${field('Project Leader', p.project_leader)}
          ${field('Sex', p.project_leader_sex)}
          ${field('Duration (months)', p.duration)}
          ${field('Start Date', p.start_date)}
          ${field('End Date', p.end_date)}
          ${field('Implementing College / Department', p.department)}
        </div>
        ${textBlock('Address / Contact', formatAddressContact(p.address_details, p.contact_details))}`
    }),
    section({
      number: '02',
      title: 'Cooperating Agencies',
      body: textBlock('Cooperating Agencies', joinAgencyNames(p.cooperating_agency_names) || p.cooperating_agencies)
    }),
    section({
      number: '03',
      title: 'Sites of Implementation',
      body: tableBlock(
        ['Country', 'Region', 'Province', 'District', 'Municipality', 'Barangay'],
        sitesRows
      )
    }),
    section({
      number: '04',
      title: 'Type of Research',
      body: field('Type of Research', researchTypeLabel)
    }),
    section({
      number: '05',
      title: 'Priority Agenda',
      sub: agendaLabel.value || '',
      body: agendaBody || textBlock('Priority Agenda', '')
    }),
    section({
      number: '06',
      title: 'Innovation Goals',
      body: textBlock('Innovation Goals', p.innovation_goals)
    }),
    section({
      number: '07',
      title: 'Sector Relevance',
      body: textBlock('Sector Relevance', p.sector_relevance)
    }),
    section({
      number: '08',
      title: 'Sustainable Development Goals (SDG)',
      body: sdgChecklistHtml(p.sustainable_development_goals)
    }),
    section({
      number: '09',
      title: 'Executive Summary',
      body: textBlock('Executive Summary', p.executive_summary)
    }),
    section({
      number: '10',
      title: 'Introduction',
      body: `${textBlock('10.1 Rationale / Significance', p.rationale)}
        ${textBlock('10.2 Scientific Basis / Theoretical Framework', p.theoretical_framework)}
        ${textBlock('10.3 General Objective', p.general_objective)}
        ${textBlock('10.4 Specific Objectives', p.specific_objectives)}`
    }),
    section({
      number: '11',
      title: 'Review of Literature',
      body: textBlock('Review of Literature', p.review_of_literature)
    }),
    section({
      number: '12',
      title: 'Methodology',
      body: textBlock('Methodology', p.methodology)
    }),
    section({
      number: '13',
      title: 'Technology Roadmap',
      body: fileField('Technology Roadmap', p.technology_roadmap_file)
    }),
    section({
      number: '14',
      title: 'Expected Outputs (6Ps)',
      body: sixPsBody || textBlock('Expected Outputs', '')
    })
  ]
}

const proposalSectionsB = () => {
  const p = proposal

  // Section 19: the interactive GAD Checklist 2, printed as the assessment table plus the
  // total GAD score and its interpretation.
  const gadSummary = gadChecklistSummary(p.gad_checklist)
  const gadRows = GAD_ITEMS.map((item) => {
    const response = p.gad_checklist?.responses?.[item.key] || ''
    const option = GAD_RESPONSE_OPTIONS.find((entry) => entry.key === response)
    const score = gadItemScore(p.gad_checklist, item.key)
    return [
      item.key,
      item.question,
      option ? option.label : '—',
      score === null ? '—' : formatGadScore(score)
    ]
  })

  const logFrameRows = (p.logical_framework || []).map((r) => [r.outcome_indicator, r.output_indicator])
  const personnelRows = (p.personnel_requirements || []).map((r) => [r.position, formatTimeDevoted(r.effort), r.responsibilities])
  const otherProjectsRows = (p.other_projects || []).map((r) => [
    r.project_title,
    r.funding_agency,
    r.involvement
  ])

  const supportFiles = (p.supporting_documents || [])
    .map((f) => `<li>${escapeHtml(f.name || '')}</li>`)
    .join('')

  return [
    section({
      number: '15',
      title: 'Potential Outcomes',
      body: textBlock('Potential Outcomes', p.potential_outcomes)
    }),
    section({
      number: '16',
      title: 'Potential Impacts (2Is)',
      body: `${textBlock('a. Economic Impact', p.economic_impact)}
        ${textBlock('b. Social / Ethical Impact', p.social_ethical_impact)}`
    }),
    section({
      number: '17',
      title: 'Target Beneficiaries',
      body: textBlock('Target Beneficiaries', p.target_beneficiaries)
    }),
    section({
      number: '18',
      title: 'Sustainability Plan',
      body: textBlock('Sustainability Plan', p.sustainability_plan)
    }),
    section({
      number: '19',
      title: 'Gender and Development (GAD) Score',
      body: `${textBlock('Total GAD Score', `${gadSummary.formattedTotal} / ${gadSummary.maxScore}`)}
        ${textBlock(
          'Interpretation',
          gadSummary.completed && gadSummary.interpretation
            ? gadSummary.interpretation.label
            : 'Assessment incomplete - not every GAD assessment item has a response.'
        )}
        ${tableBlock(['Item', 'Assessment Item', 'Response', 'Score'], gadRows)}
        ${p.gad_file_name ? textBlock('Previously uploaded GAD document', p.gad_file_name) : ''}`
    }),
    section({
      number: '20',
      title: 'Limitations of the Project',
      body: textBlock('Limitations', p.limitations)
    }),
    section({
      number: '21',
      title: 'Risk Management Plan',
      body: riskManagementRows.value.length
        ? tableBlock(RISK_COLUMNS.map((column) => column.label), riskManagementRows.value)
        : textBlock('Risks & Assumptions', p.risks_assumptions)
    }),
    section({
      number: '22',
      title: 'Logical Framework',
      sub: 'Outcome and Output Indicators',
      body: tableBlock(['Outcome Indicators', 'Output Indicators / Physical Target'], logFrameRows)
    }),
    section({
      number: '23',
      title: 'Literature Cited',
      body: textBlock('Literature Cited', p.literature_cited)
    }),
    section({
      number: '24',
      title: 'Personnel Requirement',
      body: tableBlock(['Position', '% Time Devoted', 'Responsibilities'], personnelRows)
    }),
    section({
      number: '25',
      title: 'Line-Item Budget Requirement',
      // The stored name (set by the upload) describes a reopened draft; the local file
      // only exists while it is still selected in this session.
      body: fileField('Line-Item Budget File', p.budget_file_name || p.line_item_budget_file)
    }),
    section({
      number: '26',
      title: 'Other Ongoing Projects',
      sub: 'Being handled by the Project Leader',
      body: `${field('Number of other projects', p.other_projects_number)}
        ${tableBlock(['Title', 'Funding Agency', 'Involvement'], otherProjectsRows)}`
    }),
    section({
      number: '27',
      title: 'Other Supporting Documents',
      body: supportFiles
        ? `<ul class="file-list">${supportFiles}</ul>`
        : textBlock('Supporting Documents', '')
    })
  ]
}

// ===== VALIDATION =====
const isBlank = (val) => !val || (typeof val === 'string' && val.trim() === '')

const validateStep1 = () => {
  // Clear previous errors
  Object.keys(errors).forEach(key => delete errors[key])

  // 01 - Project Profile
  // Program Title is optional: the proponent may leave it empty, reuse one of their
  // own titles or create a new one, so nothing here blocks the form when it is empty.
  if (isBlank(proposal.project_title)) errors.project_title = 'Project Title is required.'
  if (isBlank(proposal.project_leader)) errors.project_leader = 'Project Leader is required.'
  if (isBlank(proposal.project_leader_sex)) errors.project_leader_sex = 'Please select a sex.'
  if (!DURATION_OPTIONS.includes(String(proposal.duration))) errors.duration = 'Please select a valid project duration (12, 24, or 36 months).'
  if (isBlank(proposal.start_date)) errors.start_date = 'Start Date is required.'
  if (isBlank(proposal.end_date)) {
    errors.end_date = 'End Date is required.'
  } else {
    // The End Date is calculated from the start date and the duration. The field is
    // read-only, so this only reports a value that reached the form from somewhere else.
    const endDateError = projectEndDateError(proposal.start_date, proposal.duration, proposal.end_date)
    if (endDateError) errors.end_date = endDateError
  }
  if (isBlank(proposal.department)) errors.department = 'Implementing College/Department is required.'
  // 01 - Address and Contact (replacing the old combined "Address / Contact"):
  // the address must be complete for the selected administrative hierarchy and
  // the contact must match its selected type.
  const addressError = validateAddress(proposal.address_details, {
    hasProvinces: addressCascade.provinceOptions.length > 0,
    manual: addressCascade.manual,
    manualBarangay: addressCascade.manualBarangay,
    // An independent city (City of Isabela, City of Cotabato) belongs to no
    // province and no district, so neither level is required for its address.
    independentCity: addressCascade.independentCity
  })
  if (addressError) errors.address = addressError
  const contactError = validateContact(proposal.contact_details)
  if (contactError) errors.contact = contactError

  // 02 - Cooperating Agencies: at least one agency from the shared directory. A
  // proposal saved before the checklist (free text only) keeps the previous rule.
  if (!normalizeSelectedIds(proposal.cooperating_agency_ids).length && isBlank(proposal.cooperating_agencies)) {
    errors.cooperating_agencies = 'Please select at least one cooperating agency.'
  }

  // 03 - Sites of Implementation. Each row knows which levels its selected
  // hierarchy actually has, so a province in NCR is not reported as missing; the
  // District is optional and is never reported either.
  if (!proposal.sites.length) {
    siteRowErrors.value = []
    errors.sites = 'At least one site of implementation is required.'
  } else {
    const perRow = []
    const siteMessages = proposal.sites
      .map((site, index) => {
        const message = siteRowRefs[index]?.validate?.()
          // Fallback only if the row is not mounted: the universally required parts.
          || (() => {
            const missing = ['country', 'region', 'municipality', 'barangay'].find((field) => isBlank(site[field]))
            return missing ? `complete the ${missing}.` : ''
          })()
        perRow[index] = message
        return message ? `Site ${index + 1}: ${message}` : ''
      })
      .filter(Boolean)
    siteRowErrors.value = perRow
    if (siteMessages.length) errors.sites = siteMessages.join(' ')
  }

  // 04 - Research Type
  if (isBlank(proposal.research_type)) errors.research_type = 'Please select a research type.'

  // 05 - Priority Agenda
  const selectedAgendas = Object.entries(proposal.priority_agendas).filter(([, v]) => v.selected)
  if (selectedAgendas.length === 0) {
    errors.priority_agendas = 'Please select at least one Priority Agenda.'
  } else {
    const hasEmptyValue = selectedAgendas.some(([, v]) => isBlank(v.value))
    if (hasEmptyValue) errors.priority_agendas = 'Please fill in the details for each selected Priority Agenda.'
  }

  // 06-09 - Text sections
  if (isBlank(proposal.innovation_goals)) errors.innovation_goals = 'Innovation Goals is required.'
  if (isBlank(proposal.sector_relevance)) errors.sector_relevance = 'Sector Relevance is required.'
  if (!Array.isArray(proposal.sustainable_development_goals) || proposal.sustainable_development_goals.length === 0) errors.sustainable_development_goals = 'Please select at least one SDG.'
  if (isBlank(proposal.executive_summary)) errors.executive_summary = 'Executive Summary is required.'

  // 10 - Introduction
  if (isBlank(proposal.rationale)) errors.rationale = 'Rationale / Significance is required.'
  if (isBlank(proposal.theoretical_framework)) errors.theoretical_framework = 'Theoretical Framework is required.'
  if (isBlank(proposal.general_objective)) errors.general_objective = 'General Objective is required.'
  if (isBlank(proposal.specific_objectives)) errors.specific_objectives = 'Specific Objectives is required.'

  // 11 - Review of Literature
  if (isBlank(proposal.review_of_literature)) errors.review_of_literature = 'Review of Literature is required.'

  // 12 - Methodology
  if (isBlank(proposal.methodology)) errors.methodology = 'Methodology is required.'

  // 14-16 - Outputs, Outcomes, Impacts
  const selectedOutputs = Object.entries(proposal.expected_outputs).filter(([, v]) => v.selected)
  if (selectedOutputs.length === 0) {
    errors.expected_outputs = 'Please select at least one Expected Output (6P).'
  } else {
    const hasEmptyValue = selectedOutputs.some(([, v]) => isBlank(v.value))
    if (hasEmptyValue) errors.expected_outputs = 'Please fill in the details for each selected Expected Output (6P).'
  }
  if (isBlank(proposal.potential_outcomes)) errors.potential_outcomes = 'Potential Outcomes is required.'
  if (isBlank(proposal.economic_impact)) errors.economic_impact = 'Economic Impact is required.'
  if (isBlank(proposal.social_ethical_impact)) errors.social_ethical_impact = 'Social / Ethical Impact is required.'

  // 17-18
  if (isBlank(proposal.target_beneficiaries)) errors.target_beneficiaries = 'Target Beneficiaries is required.'
  if (isBlank(proposal.sustainability_plan)) errors.sustainability_plan = 'Sustainability Plan is required.'

  // 19 - GAD Score: every one of the 17 GAD Checklist 2 items must have a response.
  const gadResult = gadChecklistValidation(proposal.gad_checklist)
  if (!gadResult.valid) errors.gad_checklist = gadResult.message

  // 20-21
  if (isBlank(proposal.limitations)) errors.limitations = 'Limitations is required.'
  // 21 - Risk Management Plan. The section was already required before the table existed,
  // so a submission still needs it: every entry the proponent started must be complete and
  // at least one entry must exist. A proposal whose plan is only the old single text (no
  // structured entry started) stays valid, so an older record is never blocked by this
  // change, and the message names the row that is incomplete.
  const riskPlan = validateRiskPlan(proposal.risk_management, { legacyText: proposal.risks_assumptions })
  if (!riskPlan.valid) errors.risk_management = riskPlan.message

  // 22 - Logical Framework
  if (!proposal.logical_framework.length) {
    errors.logical_framework = 'At least one Logical Framework row is required.'
  } else {
    const hasIncompleteRow = proposal.logical_framework.some(row =>
      isBlank(row.outcome_indicator) || isBlank(row.output_indicator)
    )
    if (hasIncompleteRow) errors.logical_framework = 'All Logical Framework fields must be filled.'
  }

  // 23 - Literature Cited
  if (isBlank(proposal.literature_cited)) errors.literature_cited = 'Literature Cited is required.'

  // 24 - Personnel. Every field must be filled, and "% Time Devoted" must be a number
  // between 0 and 100 (the field only accepts a number; the message names the row).
  if (!proposal.personnel_requirements.length) {
    errors.personnel_requirements = 'At least one personnel entry is required.'
  } else {
    const hasIncompletePersonnel = proposal.personnel_requirements.some(row =>
      isBlank(row.position) || isBlank(row.effort) || isBlank(row.responsibilities)
    )
    if (hasIncompletePersonnel) errors.personnel_requirements = 'All personnel fields must be filled.'

    // A "% Time Devoted" that is not a number between 0 and 100 (the field only accepts
    // a number, so this is a value saved before the field was numeric) is reported on the
    // same section message, with the row number, and the cell itself shows it too.
    const personnelTime = validateTimeDevotedRows(proposal.personnel_requirements)
    if (!personnelTime.valid) {
      errors.personnel_requirements = isBlank(errors.personnel_requirements)
        ? personnelTime.message
        : `${errors.personnel_requirements} ${personnelTime.message}`
    }
  }

  // 25 - Budget is optional, as is section 26 (Other Ongoing Projects). Leaving
  // the budget file empty must never block a draft or a submission; an entered
  // file is still carried and stored by the normal save path.
  return Object.keys(errors).length === 0
}

/**
 * Once the banner has appeared, every edit is validated against the current form
 * state. A field that the proponent has just completed loses its error immediately
 * (including a site row whose last missing level was just chosen), instead of the
 * banner continuing to show a stale message until the next Continue/Submit.
 */
watch(proposal, () => {
  if (showValidation.value) validateStep1()
  // `post`: the site rows validate through their component instances, whose props
  // receive the new selection during the normal render. Validating before that render
  // read the previous value and left a just-completed site reported as incomplete.
}, { deep: true, flush: 'post' })

const errorList = computed(() => {
  return Object.entries(errors).map(([field, message]) => ({
    field,
    message
  }))
})

/**
 * The same errors grouped by section, in validation order. Each group carries
 * the section number, title and page, so the banner can name and navigate to
 * every incomplete section. The banner shows all groups, not only the page on
 * screen: a proponent can jump straight to any of them.
 */
const incompleteSections = computed(() => groupErrorsBySection(errorList.value, sectionRefs))

/** The section element of one field (the form renders all pages; it is located by number). */
const sectionElementOf = (fieldName) => {
  const navigation = sectionNavigation(sectionRefs[fieldName])
  if (!navigation || !modalBodyRef.value) return null
  return [...modalBodyRef.value.querySelectorAll('.form-section')].find(
    (section) => section.querySelector('.section-number')?.textContent.trim() === navigation.number,
  ) || null
}

/**
 * Scrolls to the section and, when the message identifies one, to the exact
 * field's error message. The field group is briefly highlighted so it is not
 * lost in a long section.
 */
const scrollToField = async (fieldName, message = '') => {
  // Wait for the target page's v-show to be painted before measuring anything.
  await nextTick()
  await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)))

  const sectionEl = sectionElementOf(fieldName)
  let target = sectionEl
  if (sectionEl && message) {
    const errorEl = [...sectionEl.querySelectorAll('.field-error')].find(
      (element) => element.textContent.trim() === message,
    )
    if (errorEl) target = errorEl.closest('.form-group, .subsection, .file-upload') || errorEl
  }
  if (!target && modalBodyRef.value) {
    target = modalBodyRef.value.querySelector('.has-error')
  }
  if (!target) {
    modalBodyRef.value?.scrollTo({ top: 0, behavior: 'smooth' })
    return
  }

  // Grouped site errors name one row per message; bring the first row into view and
  // mark every incomplete row (not just the combined message under the table).
  const highlighted = [target]
  if (fieldName === 'sites' && sectionEl) {
    const rows = [...sectionEl.querySelectorAll('.form-table tbody tr')]
    const indexes = [...String(message).matchAll(/Site (\d+):/g)].map((match) => Number(match[1]) - 1)
    const firstRow = rows[indexes[0]]
    if (firstRow) target = firstRow
    for (const index of indexes) {
      if (rows[index]) highlighted.push(rows[index])
    }
  }

  // Scroll the form's own scroll container instead of relying on scrollIntoView,
  // whose target can be the page behind the modal. The section/page is already
  // active at this point, so the measurement is against the visible layout.
  const body = modalBodyRef.value
  if (body) {
    const bodyRect = body.getBoundingClientRect()
    const targetRect = target.getBoundingClientRect()
    const centered = body.scrollTop + (targetRect.top - bodyRect.top)
      - Math.max(16, (body.clientHeight - targetRect.height) / 2)
    body.scrollTo({ top: Math.max(0, centered), behavior: 'smooth' })
  } else {
    target.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }

  for (const element of highlighted) element.classList.add('validation-highlight')
  window.setTimeout(() => {
    for (const element of highlighted) element.classList.remove('validation-highlight')
  }, 2400)
}

/**
 * Navigates to one incomplete field: shows its page, then scrolls to and
 * highlights the field. Used by the section links in the banner.
 */
const goToError = async (entry) => {
  if (!entry) return
  const targetSubstep = substepOfField(sectionRefs, entry.field)
  if (targetSubstep && targetSubstep !== currentSubstep.value) {
    goToSubstep(targetSubstep, { keepValidation: true })
    await nextTick()
    // goToSubstep schedules its own "back to top" scroll; let that run first so the
    // field scroll below is the final action and cannot be overwritten.
    await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)))
  }
  await scrollToField(entry.field, entry.message)
}

/**
 * Opens the form with every incomplete section listed and the first one in view.
 * Exposed so the Review & Submit step can send the user back here instead of
 * showing only a count.
 */
async function showIncompleteSections() {
  showValidation.value = true
  validateStep1()
  await nextTick()
  const first = incompleteSections.value[0]?.errors?.[0]
  if (first) {
    await goToError(first)
  } else {
    modalBodyRef.value?.scrollTo({ top: 0, behavior: 'smooth' })
  }
}

// ===== SUBSTEPS OF STEP 2 (PROPOSAL DETAILS) =====
// The 27 sections of this step are presented as consecutive pages ("substeps") so a
// proponent completes a small group of fields at a time instead of scrolling one very
// long form. The pages are defined in utils/proposalSubsteps.js as slices of the
// existing section order - no field is moved, renamed or removed - and the four main
// steps of the workflow are unchanged.
const substepCount = PROPOSAL_SUBSTEP_COUNT
// The pages themselves live in utils/proposalSubsteps.js; the template only renders
// them (the dots) and the panels are shown by their number.
const SUBSTEPS = PROPOSAL_SUBSTEPS
const currentSubstep = ref(1)
const isFirstSubstep = computed(() => currentSubstep.value === 1)
const isLastSubstep = computed(() => currentSubstep.value === substepCount)
const currentSubstepName = computed(() => substepTitle(currentSubstep.value))

/** The validation errors of the page on screen (the banner lists only those). */
const pageErrorsOf = (number) => errorsOfSubstep(errorList.value, sectionRefs, number)

/**
 * The details step no longer saves on its own: it hands its current values to the
 * workflow owner, which drives the one save path in Review & Submit. That save path
 * knows every attachment (technology map, budget, signature, endorsement PDF) and the
 * certification data, so a draft saved from any step stores all of it - instead of this
 * step sending a partial payload that used to blank fields it did not include.
 */
const saveAsDraft = () => {
  // A value that never lost focus is still formatted before it leaves the step.
  proposal.project_leader = formatPersonName(proposal.project_leader)
  emit('savedraft', { ...proposal })
}

const goNext = async () => {
  showValidation.value = true
  const isValid = validateStep1()
  if (!isValid) {
    // The banner lists every incomplete section. Bring the first one into view (its
    // page is opened if needed) and highlight the exact field, so the proponent lands
    // on the problem instead of on an alert that only counts it.
    await goToError(errorList.value[0])
    await showAlert(
      `Please complete ${incompleteSections.value.length} incomplete section(s) before proceeding to the next step.`,
      { type: 'warning', title: 'Incomplete Proposal' }
    )
    return
  }
  proposal.project_leader = formatPersonName(proposal.project_leader)
  emit('next', { ...proposal })
}

/** Shows a page: its content returns to the top and the red state starts clean. */
const goToSubstep = (number, { keepValidation = false } = {}) => {
  currentSubstep.value = clampSubstep(number)
  if (!keepValidation) showValidation.value = false
  nextTick(() => {
    modalBodyRef.value?.scrollTo({ top: 0, behavior: 'auto' })
  })
}

const goToPreviousSubstep = () => {
  if (!isFirstSubstep.value) goToSubstep(currentSubstep.value - 1)
}

/** Brings the first error of the page on screen into view. */
const scrollToFirstPageError = async (pageErrors) => {
  await nextTick()
  const field = pageErrors[0]?.field
  if (field) {
    scrollToField(field)
    return
  }
  if (errorBannerRef.value) {
    errorBannerRef.value.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
}

/**
 * The footer's primary action. On every page but the last it advances one page, and
 * only once that page is complete: the pages after it ask for their own fields in
 * turn. On the last page it runs the existing "continue to step 3" flow, which still
 * validates the whole form before handing over to Certification & Endorsement.
 */
const goToNextSubstepOrContinue = async () => {
  if (isLastSubstep.value) {
    await goNext()
    return
  }
  showValidation.value = true
  validateStep1()
  const pageErrors = pageErrorsOf(currentSubstep.value)
  if (pageErrors.length === 0) {
    goToSubstep(currentSubstep.value + 1)
    return
  }
  await scrollToFirstPageError(pageErrors)
  await showAlert(
    `Please complete the ${pageErrors.length} required field(s) on this page before continuing.`,
    { type: 'warning', title: 'Incomplete Section' }
  )
}

// Section 25: the template is the one active right now, read from the backend; a
// replacement by the administrator is picked up on the next click, with no rebuild.
const downloadBudgetFormat = async () => {
  try {
    const [meta, blob] = await Promise.all([
      fetchDocumentTemplate(DOCUMENT_TEMPLATE_TYPE.LIB),
      fetchDocumentTemplateBlob(DOCUMENT_TEMPLATE_TYPE.LIB, { download: true }),
    ])
    saveTemplateBlob(
      blob,
      meta?.activeVersion?.originalFileName || LINE_ITEM_BUDGET_TEMPLATE_FALLBACK_FILE_NAME,
    )
  } catch (err) {
    await showAlert(
      templateErrorMessage(
        err,
        'The Line-Item Budget template could not be downloaded. Please try again.',
      ),
      { type: 'error', title: 'Template Not Retrieved' },
    )
  }
}

// Load the reusable program titles once, then refresh them whenever the form is
// (re)opened so a title created in the meantime is available in the dropdown.
onMounted(() => {
  fetchExistingProgramTitles()
  // Section 05: the framework heading and the agenda list come from the master data.
  loadAgendaConfig()
})
watch(() => props.modelValue, (isOpen) => {
  if (isOpen) {
    fetchExistingProgramTitles()
    loadAgendaConfig()
  }
})
</script>

<style scoped>
/* A proposal that predates the interactive GAD checklist keeps its uploaded document name. */
.gad-legacy-file {
  margin: 14px 0 0;
  font-size: var(--ui-font-small);
  color: #475569;
}

/* ===== BACKDROP ===== */
.modal-backdrop {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.7);
  backdrop-filter: blur(4px);
  display: flex;
  justify-content: center;
  align-items: center;
  z-index: 1000;
  padding: 20px;
}

/* ===== CONTAINER ===== */
.modal-container {
  background: #f8fafc;
  width: 100%;
  max-width: 1100px;
  max-height: 92vh;
  border-radius: 16px;
  display: flex;
  flex-direction: column;
  box-shadow: 0 25px 50px -12px rgba(0, 0, 0, 0.25);
  overflow: hidden;
}

/* ===== HEADER ===== */
.modal-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20px 28px;
  background: #fff;
  border-bottom: 1px solid #e2e8f0;
  flex-shrink: 0;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.header-left h2 {
  font-size: var(--ui-font-page-title);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  margin: 0;
}

.header-badge {
  background: #eef2ff;
  color: #4f46e5;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  padding: 4px 10px;
  border-radius: 20px;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

/* Layout only; the download colour comes from assets/actions.css. */
.btn-download {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

.close-btn {
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: none;
  border: none;
  font-size: var(--ui-icon-xl);
  color: #94a3b8;
  cursor: pointer;
  border-radius: 8px;
  transition: all 0.15s;
}

.close-btn:hover {
  background: #f1f5f9;
  color: #475569;
}

/* ===== PROGRESS BAR ===== */
.progress-bar {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0;
  padding: 20px 28px;
  background: #fff;
  border-bottom: 1px solid #e2e8f0;
  flex-shrink: 0;
}

.progress-step {
  display: flex;
  align-items: center;
  gap: 8px;
}

.step-number {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-semibold);
  background: #e2e8f0;
  color: #94a3b8;
  transition: all 0.2s;
}

.progress-step.active .step-number {
  background: #4f46e5;
  color: #fff;
}

.step-label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: #94a3b8;
}

.progress-step.active .step-label {
  color: #1e293b;
  font-weight: var(--ui-weight-semibold);
}

/* The steps already completed (step 1 once a call has been selected). */
.progress-step.completed .step-number {
  background: #10b981;
  color: #fff;
  font-size: var(--ui-font-caption);
}

.progress-step.completed .step-label {
  color: #10b981;
  font-weight: var(--ui-weight-semibold);
}

.progress-step.completed {
  cursor: pointer;
}

.progress-line.filled {
  background: #10b981;
}

.progress-line {
  width: 60px;
  height: 2px;
  background: #e2e8f0;
  margin: 0 12px;
}

/* ===== SUBSTEP BAR (progress inside step 2) ===== */
/* Sits under the four-step bar and only describes the pages of this step, so the two
   are never confused: the main steps stay exactly as they were. */
.substep-bar {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  padding: 12px 28px;
  background: #f8fafc;
  border-bottom: 1px solid #e2e8f0;
  flex-shrink: 0;
}

.substep-info {
  display: flex;
  align-items: center;
  gap: 8px;
}

.substep-title {
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-bold);
  color: #1e293b;
}

.substep-count {
  padding: 2px 10px;
  border-radius: 999px;
  background: #eef2ff;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  color: #4338ca;
  white-space: nowrap;
}

.substep-dots {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.substep-dot {
  width: 26px;
  height: 26px;
  padding: 0;
  border: 1px solid #e2e8f0;
  border-radius: 50%;
  background: #fff;
  font-family: inherit;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-muted);
  cursor: pointer;
  transition: all 0.15s;
}

.substep-dot:hover:not(:disabled) {
  border-color: #4f46e5;
  color: #4f46e5;
}

/* A page already visited can be reopened; the current and the coming pages cannot
   (they are reached through Next, which validates the page on screen). */
.substep-dot:disabled {
  cursor: default;
}

.substep-dot.is-done {
  background: #10b981;
  border-color: #10b981;
  color: #fff;
}

.substep-dot.is-active {
  background: #4f46e5;
  border-color: #4f46e5;
  color: #fff;
}

.substep-name {
  margin-left: auto;
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
}

/* ===== VALIDATION BANNER ===== */
.validation-banner {
  display: flex;
  gap: 12px;
  padding: 14px 20px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  border-left: 4px solid #dc2626;
  margin: 0;
  flex-shrink: 0;
  max-height: 150px;
  overflow-y: auto;
}

.banner-icon {
  font-size: var(--ui-icon-xl);
  color: #dc2626;
  flex-shrink: 0;
  line-height: var(--ui-line-none);
}

.banner-content {
  flex: 1;
}

.banner-content strong {
  display: block;
  font-size: var(--ui-font-body);
  color: #991b1b;
  margin-bottom: 6px;
}

.banner-content ul {
  margin: 0;
  padding-left: 18px;
  list-style: disc;
}

.banner-content li {
  font-size: var(--ui-font-caption);
  color: #b91c1c;
  margin-bottom: 2px;
  line-height: var(--ui-line-snug);
}

.banner-content li a {
  color: #b91c1c;
  text-decoration: underline;
  cursor: pointer;
}

.banner-content li a:hover {
  color: #991b1b;
}

/* One block per incomplete section: the section name is the navigation control,
   and its individual messages sit beneath it. */
.banner-content .validation-section-list {
  padding-left: 0;
  list-style: none;
}

.banner-content .validation-section-group + .validation-section-group {
  margin-top: 6px;
}

.banner-content .validation-section-link {
  padding: 0;
  border: 0;
  background: none;
  color: #991b1b;
  font: inherit;
  font-weight: var(--ui-weight-bold);
  text-align: left;
  text-decoration: underline;
  cursor: pointer;
}

.banner-content .validation-section-link:hover,
.banner-content .validation-section-link:focus-visible {
  color: #7f1d1d;
}

.banner-content .validation-field-list {
  margin: 2px 0 0;
  padding-left: 18px;
}

/* The field the user jumped to is briefly outlined, on top of its own red error
   border, so a long section cannot hide it. */
.validation-highlight {
  outline: 2px solid #f59e0b;
  outline-offset: 3px;
  border-radius: 6px;
  animation: validation-highlight-pulse 1.2s ease-in-out 2;
}

/* Site rows show their own message directly beneath the row. */
.has-error-row > td {
  background: #fff7f7;
}

.site-error-row > td {
  padding-top: 0;
  border-top: none;
}

.site-error-row .field-error {
  margin: 0 0 8px;
}

@keyframes validation-highlight-pulse {
  50% {
    background-color: rgba(245, 158, 11, 0.12);
  }
}

/* ===== BODY ===== */
.modal-body {
  padding: 24px 28px;
  overflow-y: auto;
  flex: 1;
}

/* ===== FORM SECTIONS ===== */
.form-section {
  margin-bottom: 28px;
}

/* ===== SECTION 21: RISK MANAGEMENT PLAN ===== */
/* A proposal saved before the table existed keeps its single-text plan: it is shown,
   never lost, and is replaced only when the proponent adds structured entries. */
.risk-legacy-note {
  margin: 14px 0 0;
  padding: 10px 14px;
  background: #f8faff;
  border-left: 4px solid #94a3b8;
  border-radius: 8px;
  font-size: var(--ui-font-caption);
  line-height: var(--ui-line-body);
  color: #475569;
}

.risk-legacy-text {
  display: block;
  margin-top: 6px;
  white-space: pre-wrap;
  color: #1e293b;
}


/* ===== SECTION 23: LITERATURE CITED ===== */
/* The instruction sits above the list, clearly apart from the Add Reference button. */
.reference-instruction {
  margin: 0 0 14px 0;
  padding: 10px 14px;
  background: #f8faff;
  border-left: 4px solid #4f46e5;
  border-radius: 8px;
  font-size: var(--ui-font-small);
  line-height: var(--ui-line-body);
  color: #475569;
}

.reference-list {
  margin: 0 0 14px 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.reference-entry {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
}

.reference-entry-main {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.reference-badge {
  align-self: flex-start;
  padding: 2px 9px;
  border-radius: 20px;
  background: #eef2ff;
  color: #4f46e5;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
}

/* APA uses a hanging indent: the first line starts at the margin, the rest are
   indented. */
.reference-text {
  font-size: var(--ui-font-small);
  line-height: var(--ui-line-body);
  color: #1e293b;
  padding-left: 2em;
  text-indent: -2em;
  overflow-wrap: anywhere;
}

.reference-actions {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
}

@media (max-width: 640px) {
  .reference-entry {
    flex-direction: column;
    align-items: stretch;
  }

  .reference-actions {
    justify-content: flex-end;
  }
}

/* Step 1 selection carried into this step: a slim strip that names the Call for
   Proposal this proposal is being prepared for, with the action to change it. */
.selected-call {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 20px;
  padding: 12px 16px;
  background: #eef2ff;
  border: 1px solid #c7d2fe;
  border-radius: 12px;
}

.selected-call-info {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
  min-width: 0;
}

.selected-call-label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-caps);
  color: #4f46e5;
}

.selected-call-name {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  overflow-wrap: anywhere;
}

.selected-call-deadline {
  font-size: var(--ui-font-caption);
  color: #475569;
}

/* Layout only; the action colours come from assets/actions.css. */
.btn-change-call {
  flex-shrink: 0;
  border-radius: 8px;
  padding: 7px 14px;
  font-size: var(--ui-control-font-sm);
  font-weight: var(--ui-weight-semibold);
  font-family: inherit;
  cursor: pointer;
  transition: all 0.15s;
}

.section-header {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 12px;
}

.section-number {
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-bold);
  color: #ffffff;
  background: #4f46e5;
  padding: 2px 8px;
  border-radius: 4px;
}

.section-header h3 {
  font-size: var(--ui-font-body-lg);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  margin: 0;
}

.section-sub {
  font-size: var(--ui-font-caption);
  color: #94a3b8;
  font-style: italic;
}

.section-card {
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  padding: 20px;
  transition: box-shadow 0.15s;
}

.section-card:hover {
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

/* ===== VALIDATION ERROR STYLES ===== */
.req {
  color: #dc2626;
  font-weight: var(--ui-weight-regular);
}

.has-error input,
.has-error select,
.has-error textarea {
  border-color: #dc2626 !important;
  background: #fef2f2;
}

.has-error input:focus,
.has-error select:focus,
.has-error textarea:focus {
  box-shadow: 0 0 0 3px rgba(220, 38, 38, 0.1);
  border-color: #dc2626 !important;
}

.has-error-card {
  border-color: #dc2626 !important;
}

.field-error {
  display: block;
  font-size: var(--ui-font-caption);
  color: #dc2626;
  margin-top: 4px;
  font-weight: var(--ui-weight-medium);
}

/* Neutral helper text (e.g. program title load failure) shown under a field. */
.field-hint {
  display: block;
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  margin-top: 4px;
}

/* Genuine load failure is shown as a warning, distinct from the empty state. */
.field-hint-error {
  color: #b45309;
}

/* The End Date is calculated by the system. The read-only field is presented as a value the
   proponent does not edit (not as an unavailable field), and the native picker indicator is
   hidden so the calendar is not offered for a date that cannot be changed. */
.input-calculated {
  background: #f8fafc;
  color: #1c2145;
  cursor: default;
}

.input-calculated::-webkit-calendar-picker-indicator {
  display: none;
}

/* The "Create New Program Title" text input sits below its dropdown. */
.program-title-new-input {
  margin-top: 8px;
}

/* The inline "new program title" flow: the existing input plus a Cancel action that
   returns the field to what it held before the creation started. */
.program-title-new-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.program-title-new-row .program-title-new-input {
  flex: 1;
  min-width: 0;
  margin-top: 8px;
}

.program-title-new-cancel {
  margin-top: 8px;
  padding: 10px 14px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #fff;
  font-family: inherit;
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-semibold);
  color: #475569;
  white-space: nowrap;
  cursor: pointer;
  transition: background 0.15s, color 0.15s;
}

.program-title-new-cancel:hover {
  background: #f1f5f9;
  color: #1e293b;
}

/* The field's placeholder is a full sentence: on a narrow screen it gets the whole
   row so the text stays readable, without affecting any other field. */
@media (max-width: 640px) {
  .form-group--program-title {
    grid-column: 1 / -1;
  }

  .program-title-new-row {
    flex-wrap: wrap;
  }

  .program-title-new-row .program-title-new-input,
  .program-title-new-cancel {
    flex: 1 1 100%;
  }
}

.sdg-checkbox-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 6px 16px;
  margin-top: 6px;
}

.sdg-checkbox-list .sdg-checkbox {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-regular);
  line-height: var(--ui-line-snug);
  color: #475569;
  cursor: pointer;
  padding: 6px 8px;
  border-radius: 6px;
  transition: background 0.15s;
}

.sdg-checkbox-list .sdg-checkbox:hover {
  background: #f8fafc;
}

.sdg-checkbox-list .sdg-checkbox input {
  width: 16px;
  height: 16px;
  margin: 0;
  padding: 0;
  border: none;
  border-radius: 0;
  background: transparent;
  box-shadow: none;
  accent-color: #4f46e5;
  cursor: pointer;
  flex-shrink: 0;
  vertical-align: middle;
}

/* ===== FORM ELEMENTS ===== */
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-bottom: 0;
}

.form-row.three-col {
  grid-template-columns: 1fr 1fr 1fr;
}

/* Address (section 01): six cascading location controls, spaced like every other
   row of the form. The Contact section has no grid of its own - its dropdown and
   value input stack inside one .form-group under the "Contact *" heading. */
.ac-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.ac-field {
  min-width: 0;
}

/* The Contact value input sits directly below the contact-method dropdown. */
.contact-value-input {
  margin-top: 8px;
}

.ac-note {
  margin: 0 0 10px 0;
}

.ac-retry {
  margin-left: 6px;
  padding: 0;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  color: #4f46e5;
  text-decoration: underline;
}

/* The country is not a question: the Address section is Philippine-only, so the
   field shows the value the form stores ("Philippines") and is presented as a value
   the proponent does not edit - the same treatment the calculated End Date gets. */
.ac-readonly {
  background: #f8fafc;
  color: #1c2145;
  cursor: default;
}

.ac-readonly:focus {
  outline: none;
  border-color: #d1d5db;
  box-shadow: none;
}

@media (max-width: 900px) {
  .ac-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 560px) {
  .ac-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

.form-group {
  margin-bottom: 14px;
}

.form-group:last-child {
  margin-bottom: 0;
}

.form-group label {
  display: block;
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: #374151;
  margin-bottom: 6px;
}

input,
select,
textarea {
  width: 100%;
  padding: 10px 12px;
  border: 1px solid #d1d5db;
  border-radius: 8px;
  font-size: var(--ui-field-font);
  color: #1e293b;
  background: #fff;
  transition: border-color 0.15s, box-shadow 0.15s;
  box-sizing: border-box;
  font-family: inherit;
}

input:focus,
select:focus,
textarea:focus {
  outline: none;
  border-color: #4f46e5;
  box-shadow: 0 0 0 3px rgba(79, 70, 229, 0.1);
}

input::placeholder,
textarea::placeholder {
  color: #94a3b8;
}

textarea {
  resize: vertical;
  min-height: 80px;
}

select {
  cursor: pointer;
  appearance: none;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='12' height='12' viewBox='0 0 24 24' fill='none' stroke='%2394a3b8' stroke-width='2'%3E%3Cpolyline points='6 9 12 15 18 9'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 12px center;
  padding-right: 36px;
}

.input-short {
  max-width: 200px;
}

.char-count {
  display: block;
  text-align: right;
  font-size: var(--ui-font-caption);
  color: #94a3b8;
  margin-top: 4px;
}

.field-note {
  font-size: var(--ui-font-caption);
  color: #94a3b8;
  font-style: italic;
  margin: 0 0 10px 0;
}

/* ===== SUB-SECTIONS ===== */
.sub-section {
  margin-bottom: 20px;
  padding-bottom: 20px;
  border-bottom: 1px solid #f1f5f9;
}

.sub-section:last-child {
  margin-bottom: 0;
  padding-bottom: 0;
  border-bottom: none;
}

.sub-section h4 {
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-semibold);
  color: #1e293b;
  margin: 0 0 6px 0;
}

/* ===== TABLES ===== */
.table-wrapper {
  overflow-x: auto;
  margin-bottom: 12px;
}

.form-table {
  width: 100%;
  border-collapse: collapse;
  font-size: var(--ui-font-small);
}

.form-table th {
  background: #f8fafc;
  color: #1e293b;
  font-weight: var(--ui-weight-semibold);
  padding: 10px 12px;
  text-align: left;
  border-bottom: 2px solid #e2e8f0;
  white-space: nowrap;
  font-size: var(--ui-font-table-header);
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-caps);
}

.form-table td {
  padding: 6px 8px;
  border-bottom: 1px solid #f1f5f9;
  vertical-align: middle;
}

.form-table td.row-num {
  text-align: center;
  font-weight: var(--ui-weight-semibold);
  color: #94a3b8;
  width: 30px;
}

.form-table input {
  border: 1px solid #e2e8f0;
  padding: 8px 10px;
  border-radius: 6px;
  font-size: var(--ui-field-font);
  width: 100%;
  box-sizing: border-box;
}

.form-table input:focus {
  border-color: #4f46e5;
  box-shadow: 0 0 0 2px rgba(79, 70, 229, 0.08);
}

/* ===== SECTION 24: "% TIME DEVOTED" =====
   A number field with the % symbol shown beside it: the symbol is never typed, and the
   value stays a plain number between 0 and 100. */
.percent-cell {
  min-width: 130px;
}

.percent-field {
  display: flex;
  align-items: center;
  gap: 6px;
}

.percent-field input {
  text-align: right;
}

.percent-symbol {
  font-weight: var(--ui-weight-bold);
  color: #475569;
}

/* ===== BUTTONS ===== */
.btn-add {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: none;
  border: 1px dashed #cbd5e1;
  padding: 8px 16px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  color: #4f46e5;
  cursor: pointer;
  transition: all 0.15s;
}

.btn-add:hover {
  border-color: #4f46e5;
  background: #eef2ff;
}

.btn-icon {
  width: 30px;
  height: 30px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  border-radius: 6px;
  cursor: pointer;
  font-size: var(--ui-icon-xl);
  transition: all 0.15s;
}

.btn-remove {
  background: none;
  color: #94a3b8;
}

.btn-remove:hover {
  background: #fef2f2;
  color: #dc2626;
}

.btn-remove-file {
  background: none;
  border: none;
  color: #94a3b8;
  cursor: pointer;
  font-size: var(--ui-control-font-md);
  padding: 4px;
}

.btn-remove-file:hover {
  color: #dc2626;
}

/* ===== RADIO CARDS ===== */
.radio-group {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.radio-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px;
  border: 2px solid #e2e8f0;
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.15s;
}

.radio-card:hover {
  border-color: #c7d2fe;
}

.radio-card.active {
  border-color: #4f46e5;
  background: #eef2ff;
}

.radio-card input {
  display: none;
}

.radio-content {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.radio-title {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-semibold);
  color: #1e293b;
}

.radio-desc {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
}

/* ===== AGENDA ===== */
.agenda-state {
  margin: 0;
  font-size: var(--ui-font-small);
  color: var(--ui-text-muted);
}

.agenda-state-error {
  color: #dc2626;
}

.agenda-historical {
  margin-top: 14px;
  padding: 12px 16px;
  border: 1px dashed #cbd5e1;
  border-radius: 10px;
  background: #f8fafc;
}

.agenda-historical-title {
  margin: 0 0 8px;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-bold);
  color: #475569;
}

.agenda-historical ul {
  margin: 0;
  padding-left: 18px;
  font-size: var(--ui-font-small);
  color: #334155;
}

.agenda-grid {
  display: grid;
  gap: 10px;
}

.agenda-item {
  padding: 12px 16px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  transition: all 0.15s;
}

.agenda-item.selected {
  border-color: #4f46e5;
  background: #f8faff;
}

.agenda-checkbox {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
}

.agenda-checkbox input {
  display: none;
}

.checkmark {
  width: 20px;
  height: 20px;
  border: 2px solid #cbd5e1;
  border-radius: 4px;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.15s;
  flex-shrink: 0;
}

.agenda-checkbox input:checked+.checkmark {
  background: #4f46e5;
  border-color: #4f46e5;
}

.agenda-checkbox input:checked+.checkmark::after {
  content: '✓';
  color: #fff;
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-bold);
}

.agenda-label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: #1e293b;
}

.agenda-value {
  margin-top: 10px;
  margin-left: 30px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.agenda-sub {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  white-space: nowrap;
}

.agenda-value input {
  flex: 1;
  border: none;
  border-bottom: 1px solid #d1d5db;
  padding: 4px 0;
  font-size: var(--ui-field-font);
  background: transparent;
}

.agenda-value input:focus {
  outline: none;
  border-bottom-color: #4f46e5;
}

/* ===== EXPECTED OUTPUTS (6Ps) ===== */
.sixp-value {
  margin-top: 10px;
  margin-left: 30px;
}

.sixp-value textarea {
  width: 100%;
  box-sizing: border-box;
  border: 1px solid #d1d5db;
  border-radius: 8px;
  padding: 8px 10px;
  font-size: var(--ui-field-font);
  font-family: inherit;
  resize: vertical;
  background: #fff;
  transition: border-color 0.15s;
}

.sixp-value textarea:focus {
  outline: none;
  border-color: #4f46e5;
}

/* ===== FILE UPLOAD ===== */
.file-upload {
  margin-bottom: 8px;
}

.upload-area {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 24px;
  border: 2px dashed #d1d5db;
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.15s;
  color: var(--ui-text-muted);
}

.upload-area:hover {
  border-color: #4f46e5;
  background: #f8faff;
  color: #4f46e5;
}

.upload-area.small {
  flex-direction: row;
  padding: 10px 16px;
  gap: 8px;
}

.upload-hint {
  font-size: var(--ui-font-caption);
  color: #94a3b8;
}

/* ===== TECHNOLOGY MAP (section 13) ===== */
/* The upload field is labelled and documented like every other form field, but it
   sits inside the section card rather than inside a .form-group, so its label is
   styled here. */
.technology-map label {
  display: block;
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: #374151;
  margin-bottom: 6px;
}

.technology-map .upload-area {
  gap: 8px;
}

.technology-map .file-info {
  gap: 12px;
  flex-wrap: wrap;
}

.technology-map .file-name {
  font-weight: var(--ui-weight-medium);
  color: #1e293b;
  overflow-wrap: anywhere;
}

.technology-map .file-size {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
}

.file-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

/* Layout only; the action colours come from assets/actions.css. */
.btn-choose-image {
  margin-top: 4px;
  padding: 8px 16px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

.btn-replace-file {
  background: none;
  border: 1px solid #d1d5db;
  color: #475569;
  border-radius: 6px;
  padding: 4px 10px;
  font-size: var(--ui-control-font-sm);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

.btn-replace-file:hover {
  border-color: #4f46e5;
  color: #4f46e5;
}

.technology-map .btn-remove-file {
  border: 1px solid #fecaca;
  border-radius: 6px;
  padding: 4px 10px;
  font-size: var(--ui-control-font-sm);
  font-weight: var(--ui-weight-semibold);
}

.technology-map-preview {
  margin: 12px 0 0;
  padding: 10px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #fff;
  text-align: center;
}

.technology-map-preview img {
  display: block;
  max-width: 100%;
  max-height: 280px;
  margin: 0 auto;
  border-radius: 6px;
  object-fit: contain;
}

.technology-map.has-error .upload-area {
  border-color: #dc2626;
  background: #fef2f2;
  color: #b91c1c;
}

.file-info {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  margin-top: 8px;
  font-size: var(--ui-font-small);
  color: #475569;
}

.budget-actions {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}

/* Section 25: the upload control sits on its own row directly below the two
   template buttons, with vertical breathing room between the rows. */
.budget-upload {
  margin-top: 16px;
}

/* The upload control never overflows the card on narrow screens. */
.budget-upload .upload-area.small {
  max-width: 100%;
  box-sizing: border-box;
  overflow-wrap: anywhere;
}

/* Section 25: the two rule lines under the instruction - the accepted formats and
   the maximum file size. */
.budget-file-rules {
  margin: 0 0 12px 0;
  padding-left: 18px;
  list-style: disc;
  font-size: var(--ui-font-small);
  line-height: var(--ui-line-body);
  color: #475569;
}

.budget-file-rules strong {
  color: #0f172a;
  font-weight: var(--ui-weight-bold);
}

/* The selected budget file: its name and size, then Replace / Remove. */
.budget-file .file-info {
  gap: 12px;
  flex-wrap: wrap;
}

.budget-file .file-name {
  font-weight: var(--ui-weight-medium);
  color: #1e293b;
  overflow-wrap: anywhere;
}

.budget-file .file-size {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
}

.budget-file .btn-remove-file {
  border: 1px solid #fecaca;
  border-radius: 6px;
  padding: 4px 10px;
  font-size: var(--ui-control-font-sm);
  font-weight: var(--ui-weight-semibold);
}

/* A file that was rejected (wrong format or too large) is reported on the control
   itself, so the proponent sees immediately which field is wrong. */
.budget-file.has-error .upload-area {
  border-color: #dc2626;
  background: #fef2f2;
  color: #b91c1c;
}

/* Very narrow screens: the two template buttons stack full width (no horizontal
   overflow) and the upload control spans the row, which reads as the three
   stacked actions of the section. */
@media (max-width: 560px) {
  .budget-actions {
    gap: 10px;
  }

  .budget-actions .btn-outline {
    flex: 1 1 100%;
    justify-content: center;
  }

  .budget-upload .upload-area.small {
    width: 100%;
    justify-content: center;
  }
}

/* Section 25: the instruction reads as a note (accent bar + tinted panel) so it
   is clearly distinguished from the buttons below it, above all from the
   "View Line-Item Budget Template" button that opens the viewer modal. */
.budget-template-instruction {
  margin: 0 0 12px 0;
  padding: 10px 14px;
  background: #f8faff;
  border-left: 4px solid #4f46e5;
  border-radius: 8px;
  font-size: var(--ui-font-small);
  line-height: var(--ui-line-body);
  color: #475569;
}

.budget-template-instruction strong {
  color: #0f172a;
  font-weight: var(--ui-weight-bold);
}

/* Layout only; the neutral/blue tones come from assets/actions.css. */
.btn-outline {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 16px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

/* ===== FOOTER ===== */
.modal-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 28px;
  background: #fff;
  border-top: 1px solid #e2e8f0;
  flex-shrink: 0;
}

.footer-right {
  display: flex;
  gap: 10px;
}

/* The footer keeps the step's navigation (Previous / Next) next to the existing
   actions, and wraps on a narrow screen instead of overflowing. */
@media (max-width: 640px) {
  .substep-bar {
    padding: 12px 18px;
  }

  .substep-name {
    margin-left: 0;
    flex-basis: 100%;
  }

  .modal-footer {
    flex-wrap: wrap;
    gap: 10px;
  }

  .footer-right {
    flex: 1 1 100%;
    flex-wrap: wrap;
  }

  .footer-right .btn-primary,
  .footer-right .btn-outline,
  .modal-footer > .btn-secondary {
    flex: 1 1 100%;
    justify-content: center;
  }
}

/* Layout only; the colours come from assets/actions.css. */
.btn-secondary {
  padding: 10px 20px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

.btn-primary {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 24px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

.btn-primary:hover {
  transform: translateY(-1px);
}

/* ===== SCROLLBAR ===== */
.modal-body::-webkit-scrollbar {
  width: 6px;
}

.modal-body::-webkit-scrollbar-track {
  background: transparent;
}

.modal-body::-webkit-scrollbar-thumb {
  background: #cbd5e1;
  border-radius: 3px;
}

.modal-body::-webkit-scrollbar-thumb:hover {
  background: #94a3b8;
}

/* ===== EVALUATION CRITERIA MODAL ===== */
.eval-criteria-backdrop {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.7);
  backdrop-filter: blur(4px);
  display: flex;
  justify-content: center;
  align-items: center;
  z-index: 1100;
  padding: 20px;
}

.eval-criteria-modal {
  max-width: 850px;
}

/* ===========================================================================
   Dark theme
   ---------------------------------------------------------------------------
   The agenda cards, their selected state and the historical panel are already
   repainted by assets/dark-overrides.css. What remains here is the text and
   control detail base.css forces to near-white: the error messages lose their
   red, the field subtitle is too bright, and the inline agenda value keeps the
   light underline. Restated from the shared tokens; geometry is untouched.
   =========================================================================== */
@media (prefers-color-scheme: dark) {
  .agenda-sub {
    color: var(--ui-text-muted) !important;
  }

  .agenda-state-error,
  .field-error {
    color: var(--status-rejected-text) !important;
  }

  .has-error-card {
    border-color: var(--status-rejected-border) !important;
  }

  .agenda-value input {
    background-color: transparent !important;
    border: none !important;
    border-bottom: 1px solid var(--ui-border-strong) !important;
    color: var(--ui-text-body) !important;
  }

  .agenda-value input::placeholder {
    color: var(--ui-text-muted) !important;
  }

  .agenda-value input:focus {
    border-bottom-color: var(--color-primary) !important;
    box-shadow: none !important;
  }
}
</style>
