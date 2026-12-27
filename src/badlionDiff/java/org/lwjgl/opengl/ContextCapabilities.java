package org.lwjgl.opengl;

/**
 * The harness's LWJGL 2 {@code ContextCapabilities}: the context Badlion runs in on a Mac (a legacy GL 2.1 context with
 * the usual ARB extensions), so both sides take their GL 2.1 paths. Every field either side reads is here. Framebuffer
 * objects are off: Badlion's framebuffer passes (the beam-sword glow {@code Lk}, saturated texture copies {@code aFD})
 * draw offscreen and aren't part of what the harness compares (see DiffRender).
 */
@SuppressWarnings("unused")
public final class ContextCapabilities {
  /** GL 1.1-2.1 and the extensions a Mac's 2.1 context offers. */
  private static final java.util.Set<String> ON = new java.util.HashSet<>(java.util.Set.of("OpenGL11", "OpenGL12", "OpenGL13", "OpenGL14", "OpenGL15",
      "OpenGL20", "OpenGL21", "GL_ARB_multitexture", "GL_ARB_vertex_buffer_object", "GL_ARB_shader_objects", "GL_ARB_vertex_shader",
      "GL_ARB_fragment_shader", "GL_ARB_texture_env_combine",
      "GL_EXT_blend_func_separate", "GL_ARB_texture_non_power_of_two", "GL_EXT_rescale_normal", "GL_APPLE_vertex_array_object"));

  /**
   * The dirty-state fuzz (DiffGlState) turns on what the GPU particles and the beam glow need (GL 3.0, instanced arrays):
   * capabilities read after this see them ({@link GLContext#extend}).
   */
  static void add(String... caps) {
    ON.addAll(java.util.List.of(caps));
  }

  public final boolean GL_APPLE_vertex_array_object = ON.contains("GL_APPLE_vertex_array_object");
  public final boolean GL_ARB_arrays_of_arrays = ON.contains("GL_ARB_arrays_of_arrays");
  public final boolean GL_ARB_base_instance = ON.contains("GL_ARB_base_instance");
  public final boolean GL_ARB_blend_func_extended = ON.contains("GL_ARB_blend_func_extended");
  public final boolean GL_ARB_clear_buffer_object = ON.contains("GL_ARB_clear_buffer_object");
  public final boolean GL_ARB_color_buffer_float = ON.contains("GL_ARB_color_buffer_float");
  public final boolean GL_ARB_compatibility = ON.contains("GL_ARB_compatibility");
  public final boolean GL_ARB_compressed_texture_pixel_storage = ON.contains("GL_ARB_compressed_texture_pixel_storage");
  public final boolean GL_ARB_compute_shader = ON.contains("GL_ARB_compute_shader");
  public final boolean GL_ARB_copy_buffer = ON.contains("GL_ARB_copy_buffer");
  public final boolean GL_ARB_copy_image = ON.contains("GL_ARB_copy_image");
  public final boolean GL_ARB_depth_buffer_float = ON.contains("GL_ARB_depth_buffer_float");
  public final boolean GL_ARB_depth_clamp = ON.contains("GL_ARB_depth_clamp");
  public final boolean GL_ARB_depth_texture = ON.contains("GL_ARB_depth_texture");
  public final boolean GL_ARB_draw_buffers = ON.contains("GL_ARB_draw_buffers");
  public final boolean GL_ARB_draw_buffers_blend = ON.contains("GL_ARB_draw_buffers_blend");
  public final boolean GL_ARB_draw_elements_base_vertex = ON.contains("GL_ARB_draw_elements_base_vertex");
  public final boolean GL_ARB_draw_indirect = ON.contains("GL_ARB_draw_indirect");
  public final boolean GL_ARB_draw_instanced = ON.contains("GL_ARB_draw_instanced");
  public final boolean GL_ARB_explicit_attrib_location = ON.contains("GL_ARB_explicit_attrib_location");
  public final boolean GL_ARB_explicit_uniform_location = ON.contains("GL_ARB_explicit_uniform_location");
  public final boolean GL_ARB_fragment_layer_viewport = ON.contains("GL_ARB_fragment_layer_viewport");
  public final boolean GL_ARB_fragment_program = ON.contains("GL_ARB_fragment_program");
  public final boolean GL_ARB_fragment_program_shadow = ON.contains("GL_ARB_fragment_program_shadow");
  public final boolean GL_ARB_fragment_shader = ON.contains("GL_ARB_fragment_shader");
  public final boolean GL_ARB_framebuffer_object = ON.contains("GL_ARB_framebuffer_object");
  public final boolean GL_ARB_framebuffer_sRGB = ON.contains("GL_ARB_framebuffer_sRGB");
  public final boolean GL_ARB_geometry_shader4 = ON.contains("GL_ARB_geometry_shader4");
  public final boolean GL_ARB_gpu_shader5 = ON.contains("GL_ARB_gpu_shader5");
  public final boolean GL_ARB_half_float_pixel = ON.contains("GL_ARB_half_float_pixel");
  public final boolean GL_ARB_half_float_vertex = ON.contains("GL_ARB_half_float_vertex");
  public final boolean GL_ARB_instanced_arrays = ON.contains("GL_ARB_instanced_arrays");
  public final boolean GL_ARB_map_buffer_alignment = ON.contains("GL_ARB_map_buffer_alignment");
  public final boolean GL_ARB_map_buffer_range = ON.contains("GL_ARB_map_buffer_range");
  public final boolean GL_ARB_multisample = ON.contains("GL_ARB_multisample");
  public final boolean GL_ARB_multitexture = ON.contains("GL_ARB_multitexture");
  public final boolean GL_ARB_occlusion_query2 = ON.contains("GL_ARB_occlusion_query2");
  public final boolean GL_ARB_pixel_buffer_object = ON.contains("GL_ARB_pixel_buffer_object");
  public final boolean GL_ARB_seamless_cube_map = ON.contains("GL_ARB_seamless_cube_map");
  public final boolean GL_ARB_shader_objects = ON.contains("GL_ARB_shader_objects");
  public final boolean GL_ARB_shader_stencil_export = ON.contains("GL_ARB_shader_stencil_export");
  public final boolean GL_ARB_shader_texture_lod = ON.contains("GL_ARB_shader_texture_lod");
  public final boolean GL_ARB_shadow = ON.contains("GL_ARB_shadow");
  public final boolean GL_ARB_shadow_ambient = ON.contains("GL_ARB_shadow_ambient");
  public final boolean GL_ARB_stencil_texturing = ON.contains("GL_ARB_stencil_texturing");
  public final boolean GL_ARB_sync = ON.contains("GL_ARB_sync");
  public final boolean GL_ARB_tessellation_shader = ON.contains("GL_ARB_tessellation_shader");
  public final boolean GL_ARB_texture_border_clamp = ON.contains("GL_ARB_texture_border_clamp");
  public final boolean GL_ARB_texture_buffer_object = ON.contains("GL_ARB_texture_buffer_object");
  public final boolean GL_ARB_texture_cube_map = ON.contains("GL_ARB_texture_cube_map");
  public final boolean GL_ARB_texture_cube_map_array = ON.contains("GL_ARB_texture_cube_map_array");
  public final boolean GL_ARB_texture_env_combine = ON.contains("GL_ARB_texture_env_combine");
  public final boolean GL_ARB_texture_non_power_of_two = ON.contains("GL_ARB_texture_non_power_of_two");
  public final boolean GL_ARB_uniform_buffer_object = ON.contains("GL_ARB_uniform_buffer_object");
  public final boolean GL_ARB_vertex_array_object = ON.contains("GL_ARB_vertex_array_object");
  public final boolean GL_ARB_vertex_blend = ON.contains("GL_ARB_vertex_blend");
  public final boolean GL_ARB_vertex_buffer_object = ON.contains("GL_ARB_vertex_buffer_object");
  public final boolean GL_ARB_vertex_program = ON.contains("GL_ARB_vertex_program");
  public final boolean GL_ARB_vertex_shader = ON.contains("GL_ARB_vertex_shader");
  public final boolean GL_EXT_bindable_uniform = ON.contains("GL_EXT_bindable_uniform");
  public final boolean GL_EXT_blend_equation_separate = ON.contains("GL_EXT_blend_equation_separate");
  public final boolean GL_EXT_blend_func_separate = ON.contains("GL_EXT_blend_func_separate");
  public final boolean GL_EXT_blend_minmax = ON.contains("GL_EXT_blend_minmax");
  public final boolean GL_EXT_blend_subtract = ON.contains("GL_EXT_blend_subtract");
  public final boolean GL_EXT_draw_instanced = ON.contains("GL_EXT_draw_instanced");
  public final boolean GL_EXT_framebuffer_multisample = ON.contains("GL_EXT_framebuffer_multisample");
  public final boolean GL_EXT_framebuffer_object = ON.contains("GL_EXT_framebuffer_object");
  public final boolean GL_EXT_framebuffer_sRGB = ON.contains("GL_EXT_framebuffer_sRGB");
  public final boolean GL_EXT_geometry_shader4 = ON.contains("GL_EXT_geometry_shader4");
  public final boolean GL_EXT_gpu_program_parameters = ON.contains("GL_EXT_gpu_program_parameters");
  public final boolean GL_EXT_gpu_shader4 = ON.contains("GL_EXT_gpu_shader4");
  public final boolean GL_EXT_multi_draw_arrays = ON.contains("GL_EXT_multi_draw_arrays");
  public final boolean GL_EXT_packed_depth_stencil = ON.contains("GL_EXT_packed_depth_stencil");
  public final boolean GL_EXT_paletted_texture = ON.contains("GL_EXT_paletted_texture");
  public final boolean GL_EXT_rescale_normal = ON.contains("GL_EXT_rescale_normal");
  public final boolean GL_EXT_separate_shader_objects = ON.contains("GL_EXT_separate_shader_objects");
  public final boolean GL_EXT_shader_image_load_store = ON.contains("GL_EXT_shader_image_load_store");
  public final boolean GL_EXT_shadow_funcs = ON.contains("GL_EXT_shadow_funcs");
  public final boolean GL_EXT_shared_texture_palette = ON.contains("GL_EXT_shared_texture_palette");
  public final boolean GL_EXT_stencil_clear_tag = ON.contains("GL_EXT_stencil_clear_tag");
  public final boolean GL_EXT_stencil_two_side = ON.contains("GL_EXT_stencil_two_side");
  public final boolean GL_EXT_stencil_wrap = ON.contains("GL_EXT_stencil_wrap");
  public final boolean GL_EXT_texture_3d = ON.contains("GL_EXT_texture_3d");
  public final boolean GL_EXT_texture_array = ON.contains("GL_EXT_texture_array");
  public final boolean GL_EXT_texture_buffer_object = ON.contains("GL_EXT_texture_buffer_object");
  public final boolean GL_EXT_texture_integer = ON.contains("GL_EXT_texture_integer");
  public final boolean GL_EXT_texture_lod_bias = ON.contains("GL_EXT_texture_lod_bias");
  public final boolean GL_EXT_texture_sRGB = ON.contains("GL_EXT_texture_sRGB");
  public final boolean GL_EXT_vertex_shader = ON.contains("GL_EXT_vertex_shader");
  public final boolean GL_EXT_vertex_weighting = ON.contains("GL_EXT_vertex_weighting");
  public final boolean GL_NV_fog_distance = ON.contains("GL_NV_fog_distance");
  public final boolean OpenGL11 = ON.contains("OpenGL11");
  public final boolean OpenGL12 = ON.contains("OpenGL12");
  public final boolean OpenGL13 = ON.contains("OpenGL13");
  public final boolean OpenGL14 = ON.contains("OpenGL14");
  public final boolean OpenGL15 = ON.contains("OpenGL15");
  public final boolean OpenGL20 = ON.contains("OpenGL20");
  public final boolean OpenGL21 = ON.contains("OpenGL21");
  public final boolean OpenGL30 = ON.contains("OpenGL30");
  public final boolean OpenGL31 = ON.contains("OpenGL31");
  public final boolean OpenGL32 = ON.contains("OpenGL32");
  public final boolean OpenGL33 = ON.contains("OpenGL33");
  public final boolean OpenGL40 = ON.contains("OpenGL40");
  public final boolean OpenGL41 = ON.contains("OpenGL41");
  public final boolean OpenGL42 = ON.contains("OpenGL42");
  public final boolean OpenGL43 = ON.contains("OpenGL43");
  public final boolean OpenGL44 = ON.contains("OpenGL44");
  public final boolean OpenGL45 = ON.contains("OpenGL45");
}
