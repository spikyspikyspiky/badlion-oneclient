/*
 * A flat C API over FreeType for the mod's FFM calls (blcosmetics.ui.FreeType). It does what Badlion's freetype-jni
 * (com/mlomb/freetypejni) calls do for its text renderer, with plain ints and pointers so no FreeType struct layout
 * (which differs between LP64 and Windows' LLP64) reaches Java. Linked statically with FreeType into one library.
 */
#include <ft2build.h>
#include FT_FREETYPE_H

#if defined(_WIN32)
#define BLFT_EXPORT __declspec(dllexport)
#else
#define BLFT_EXPORT __attribute__((visibility("default")))
#endif

/* FT_Init_FreeType; returns the library or NULL. */
BLFT_EXPORT void *blft_init(void) {
  FT_Library lib = NULL;
  return FT_Init_FreeType(&lib) ? NULL : lib;
}

/* FT_Library_Version as major*10000 + minor*100 + patch. */
BLFT_EXPORT int blft_version(void *lib) {
  FT_Int a = 0, b = 0, c = 0;
  FT_Library_Version((FT_Library) lib, &a, &b, &c);
  return a * 10000 + b * 100 + c;
}

/* FT_New_Memory_Face (face 0); the bytes must outlive the face. Returns the face or NULL. */
BLFT_EXPORT void *blft_new_face(void *lib, const unsigned char *data, long size) {
  FT_Face face = NULL;
  return FT_New_Memory_Face((FT_Library) lib, data, (FT_Long) size, 0, &face) ? NULL : face;
}

BLFT_EXPORT void blft_done_face(void *face) { FT_Done_Face((FT_Face) face); }

/* out: units_per_EM, ascender, descender, height, underline_position, underline_thickness (font units). */
BLFT_EXPORT void blft_face_metrics(void *face, int *out) {
  FT_Face f = (FT_Face) face;
  out[0] = f->units_per_EM;
  out[1] = f->ascender;
  out[2] = f->descender;
  out[3] = f->height;
  out[4] = f->underline_position;
  out[5] = f->underline_thickness;
}

BLFT_EXPORT unsigned blft_char_index(void *face, unsigned codepoint) {
  return FT_Get_Char_Index((FT_Face) face, codepoint);
}

/* FT_Set_Pixel_Sizes; 0 on success. */
BLFT_EXPORT int blft_set_pixel_sizes(void *face, unsigned width, unsigned height) {
  return FT_Set_Pixel_Sizes((FT_Face) face, width, height);
}

/*
 * FT_Load_Glyph(face, glyph, flags); 0 on success. Then out: bitmap width, rows, pitch, bitmap_left, bitmap_top,
 * advance.x (26.6), pixel_mode; *buffer = the bitmap's bytes (valid until the next load on this face).
 */
BLFT_EXPORT int blft_load_glyph(void *face, unsigned glyph, int flags, int *out, const unsigned char **buffer) {
  FT_Face f = (FT_Face) face;
  FT_Error err = FT_Load_Glyph(f, glyph, flags);
  if (err) return err;
  FT_GlyphSlot s = f->glyph;
  out[0] = (int) s->bitmap.width;
  out[1] = (int) s->bitmap.rows;
  out[2] = s->bitmap.pitch;
  out[3] = s->bitmap_left;
  out[4] = s->bitmap_top;
  out[5] = (int) s->advance.x;
  out[6] = s->bitmap.pixel_mode;
  *buffer = s->bitmap.buffer;
  return 0;
}
